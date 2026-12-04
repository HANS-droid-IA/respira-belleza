package pe.respirabelleza.clinical;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Json;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.docs.DocumentService;
import pe.respirabelleza.security.AuthUser;

/**
 * Ficha digital "Evaluación para rinoplastia" (formato FORMATO_RINO_RESPIRA_2026).
 *
 * <p>Cada ficha crea (o actualiza) un historial en "AHOMconsulta" con un resumen, de modo que
 * aparece en la línea de tiempo del paciente junto a los demás historiales. Las respuestas de
 * las 16 secciones se guardan completas en JSONB.
 */
@Service
public class RinoEvaluacionService {

    public static final String TITULO = "Evaluación para rinoplastia";
    public static final String PLANTILLA = "FORMATO_RINO_RESPIRA_2026.docx";

    private static final Pattern KEY = Pattern.compile("^[a-z0-9_]{1,40}$");
    private static final int MAX_KEYS = 400, MAX_TEXT = 4000, MAX_ITEMS = 40;

    private final JdbcClient jdbc;
    private final ClinicalService clinical;
    private final ClinicalRepository records;
    private final DocumentService docs;
    private final DomainEvents events;

    public RinoEvaluacionService(JdbcClient jdbc, ClinicalService clinical, ClinicalRepository records,
                                 DocumentService docs, DomainEvents events) {
        this.jdbc = jdbc;
        this.clinical = clinical;
        this.records = records;
        this.docs = docs;
        this.events = events;
    }

    private static final String SELECT = """
            SELECT e.id, e.patient_id, e.record_id, e.eval_date, e.surgery_date, e.price, e.data::text AS data,
                   e.created_at, e.updated_at, c.full_name AS created_by_name, u.full_name AS updated_by_name
            FROM "AHOMevaluacion_rino" e
            JOIN "AHOMcuenta" c ON c.id = e.created_by
            LEFT JOIN "AHOMcuenta" u ON u.id = e.updated_by""";

    public List<Map<String, Object>> list(long patientId) {
        clinical.get(patientId);
        return jdbc.sql(SELECT + " WHERE e.patient_id = :p ORDER BY e.eval_date DESC, e.id DESC")
            .param("p", patientId).query(Rows.MAPPER).list();
    }

    public Map<String, Object> get(long id) {
        return jdbc.sql(SELECT + " WHERE e.id = :id").param("id", id).query(Rows.MAPPER).optional()
            .orElseThrow(() -> AppException.notFound("Evaluación no encontrada"));
    }

    @Transactional
    public Map<String, Object> create(long patientId, Object rawData, AuthUser me) {
        clinical.get(patientId);
        Map<String, Object> data = clean(rawData);
        long recordId = records.insertRecord(patientId, me.id(), TITULO, diagnosis(data), treatment(data),
                "Ficha completa en «Evaluación para rinoplastia».", null, null, null);
        long id = jdbc.sql("""
                INSERT INTO "AHOMevaluacion_rino" (patient_id, record_id, eval_date, surgery_date, price, data, created_by)
                VALUES (:p, :r, :d, :s, :pr, CAST(:j AS jsonb), :u) RETURNING id""")
            .param("p", patientId).param("r", recordId).param("d", evalDate(data)).param("s", date(data, "fecha_cirugia"))
            .param("pr", price(data)).param("j", Json.write(data)).param("u", me.id())
            .query(Long.class).single();
        events.publish("rino_evaluation.created", me.id(), "AHOMevaluacion_rino", id, Map.of("patientId", patientId));
        return get(id);
    }

    @Transactional
    public Map<String, Object> update(long id, Object rawData, AuthUser me) {
        Map<String, Object> current = get(id);
        Map<String, Object> data = clean(rawData);
        jdbc.sql("""
                UPDATE "AHOMevaluacion_rino" SET data = CAST(:j AS jsonb), eval_date = :d, surgery_date = :s, price = :pr,
                       updated_by = :u, updated_at = now() WHERE id = :id""")
            .param("j", Json.write(data)).param("d", evalDate(data)).param("s", date(data, "fecha_cirugia"))
            .param("pr", price(data)).param("u", me.id()).param("id", id).update();
        jdbc.sql("UPDATE \"AHOMconsulta\" SET diagnosis = :d, treatment = :t WHERE id = :r")
            .param("d", diagnosis(data)).param("t", treatment(data)).param("r", Rows.id(current, "record_id")).update();
        events.publish("rino_evaluation.updated", me.id(), "AHOMevaluacion_rino", id,
                Map.of("patientId", Rows.id(current, "patient_id")));
        return get(id);
    }

    /** Enlace firmado al formato Word original (registrado en la biblioteca de documentos). */
    public Map<String, Object> template(AuthUser me) {
        Long docId = jdbc.sql("SELECT id FROM \"AHOMdocumento\" WHERE file_name = :f AND active ORDER BY id LIMIT 1")
            .param("f", PLANTILLA).query(Long.class).optional()
            .orElseThrow(() -> AppException.notFound("El formato Word no está en la biblioteca de documentos"));
        return docs.link(docId, true, me);
    }

    /* ───────── Validación: solo textos y listas de textos con claves conocidas ───────── */

    @SuppressWarnings("unchecked")
    static Map<String, Object> clean(Object raw) {
        if (!(raw instanceof Map<?, ?> in)) throw AppException.badRequest("Faltan los datos de la evaluación", "VALIDATION");
        if (in.size() > MAX_KEYS) throw AppException.badRequest("La evaluación tiene demasiados campos", "VALIDATION");
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : in.entrySet()) {
            String k = String.valueOf(e.getKey());
            if (!KEY.matcher(k).matches()) throw AppException.badRequest("Campo inválido: " + k, "VALIDATION");
            Object v = e.getValue();
            if (v == null) continue;
            if (v instanceof List<?> list) {
                if (list.size() > MAX_ITEMS) throw AppException.badRequest("Demasiadas opciones en " + k, "VALIDATION");
                List<String> items = new ArrayList<>();
                for (Object o : list) {
                    String s = o == null ? "" : String.valueOf(o).trim();
                    if (s.length() > 120) throw AppException.badRequest("Opción demasiado larga en " + k, "VALIDATION");
                    if (!s.isEmpty()) items.add(s);
                }
                if (!items.isEmpty()) out.put(k, items);
            } else if (v instanceof String || v instanceof Number || v instanceof Boolean) {
                String s = String.valueOf(v).trim();
                if (s.length() > MAX_TEXT) throw AppException.badRequest("Texto demasiado largo en " + k, "VALIDATION");
                if (!s.isEmpty()) out.put(k, s);
            } else {
                throw AppException.badRequest("Valor inválido en " + k, "VALIDATION");
            }
        }
        return out;
    }

    private static String s(Map<String, Object> d, String k) {
        Object v = d.get(k);
        if (v == null) return null;
        return v instanceof List<?> l ? String.join(", ", l.stream().map(String::valueOf).toList()) : String.valueOf(v);
    }

    private static LocalDate date(Map<String, Object> d, String k) {
        String v = s(d, k);
        if (v == null) return null;
        try { return LocalDate.parse(v); }
        catch (Exception e) { throw AppException.badRequest("Fecha inválida en " + k + " (use AAAA-MM-DD)", "VALIDATION"); }
    }

    private static LocalDate evalDate(Map<String, Object> d) {
        LocalDate f = date(d, "fecha");
        return f == null ? LocalDate.now() : f;
    }

    private static BigDecimal price(Map<String, Object> d) {
        String v = s(d, "precio");
        if (v == null) return null;
        try {
            BigDecimal p = new BigDecimal(v.replace("S/", "").replace(",", "").trim());
            if (p.signum() < 0 || p.compareTo(new BigDecimal("9999999")) > 0) throw new NumberFormatException();
            return p;
        } catch (NumberFormatException e) {
            throw AppException.badRequest("El precio debe ser un número (ej.: 8500)", "VALIDATION");
        }
    }

    private static String join(String sep, String... parts) {
        List<String> l = new ArrayList<>();
        for (String p : parts) if (p != null && !p.isBlank()) l.add(p);
        return l.isEmpty() ? null : String.join(sep, l);
    }

    /** Resumen para la línea de tiempo: enfermedad + signos y síntomas + aspectos médicos clave. */
    static String diagnosis(Map<String, Object> d) {
        String tabique = "Sí".equals(s(d, "tabique_desviado")) ? "Desviación del tabique" : null;
        String cornetes = s(d, "cornetes") == null ? null : "Cornetes " + s(d, "cornetes").toLowerCase();
        String r = join(" · ", s(d, "enfermedad"), s(d, "signos_sintomas"), tabique, cornetes);
        return r == null ? null : r.length() > 4900 ? r.substring(0, 4900) : r;
    }

    static String treatment(Map<String, Object> d) {
        String r = join(" · ",
                s(d, "abordaje") == null ? null : "Abordaje " + s(d, "abordaje").toLowerCase(),
                s(d, "anestesia") == null ? null : "Anestesia " + s(d, "anestesia").toLowerCase(),
                s(d, "cartilago_requerido") == null ? null : "Cartílago: " + s(d, "cartilago_requerido").toLowerCase(),
                s(d, "fecha_cirugia") == null ? null : "Cirugía programada: " + s(d, "fecha_cirugia"),
                s(d, "precio") == null ? null : "Precio: S/ " + s(d, "precio"),
                s(d, "plan"));
        return r == null ? null : r.length() > 4900 ? r.substring(0, 4900) : r;
    }
}
