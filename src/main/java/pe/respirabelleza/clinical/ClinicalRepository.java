package pe.respirabelleza.clinical;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/** Pacientes e historiales médicos. */
@Repository
public class ClinicalRepository {

    private final JdbcClient jdbc;

    public ClinicalRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /* ───────── Pacientes ───────── */

    public Map<String, Object> findPatient(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMpaciente\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    /** Otro paciente con el mismo DNI, correo o celular (validación de perfiles duplicados). */
    public Map<String, Object> findDuplicate(String field, String value, Long exceptId) {
        String col = switch (field) {
            case "dni" -> "dni = :v";
            case "email" -> "lower(email) = lower(:v)";
            case "phone" -> "regexp_replace(phone, '\\D', '', 'g') = regexp_replace(:v, '\\D', '', 'g')";
            default -> throw new IllegalArgumentException(field);
        };
        return jdbc.sql("SELECT id, dni, full_name FROM \"AHOMpaciente\" WHERE " + col + " AND id <> :x LIMIT 1")
            .param("v", value).param("x", exceptId == null ? -1 : exceptId)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public boolean dniExists(String dni) {
        return jdbc.sql("SELECT count(*) FROM \"AHOMpaciente\" WHERE dni = :d").param("d", dni).query(Long.class).single() > 0;
    }

    public List<Map<String, Object>> searchPatients(String q) {
        String sql = """
                SELECT p.*, (SELECT count(*) FROM "AHOMconsulta" m WHERE m.patient_id = p.id) AS records
                FROM "AHOMpaciente" p""";
        if (q == null || q.isBlank()) {
            return jdbc.sql(sql + " ORDER BY p.full_name LIMIT 300").query(Rows.MAPPER).list();
        }
        return jdbc.sql(sql + " WHERE p.full_name ILIKE :q OR p.dni LIKE :q ORDER BY p.full_name LIMIT 300")
            .param("q", "%" + q.trim() + "%").query(Rows.MAPPER).list();
    }

    public long insertPatient(String dni, String name, LocalDate birth, String phone, String email,
                              String allergies, long createdBy) {
        return jdbc.sql("""
                INSERT INTO "AHOMpaciente" (dni, full_name, birth_date, phone, email, allergies, created_by)
                VALUES (:dni, :n, :b, :p, :e, :a, :c) RETURNING id""")
            .param("dni", dni).param("n", name).param("b", birth).param("p", phone)
            .param("e", email).param("a", allergies).param("c", createdBy)
            .query(Long.class).single();
    }

    /** Actualización parcial con lista blanca de columnas. */
    public void updatePatient(long id, Map<String, Object> changes) {
        List<String> allowed = List.of("full_name", "birth_date", "phone", "email", "allergies");
        List<String> sets = new ArrayList<>();
        Map<String, Object> p = new HashMap<>();
        changes.forEach((k, v) -> {
            if (allowed.contains(k)) { sets.add(k + " = :" + k); p.put(k, v); }
        });
        if (sets.isEmpty()) return;
        p.put("id", id);
        jdbc.sql("UPDATE \"AHOMpaciente\" SET " + String.join(", ", sets) + " WHERE id = :id").params(p).update();
    }

    /* ───────── Historiales ───────── */

    public List<Map<String, Object>> recordsByPatient(long patientId) {
        return jdbc.sql("""
                SELECT m.id, m.patient_id, m.title, m.diagnosis, m.treatment, m.notes,
                       m.file_name, m.file_mime, m.created_at,
                       u.full_name AS author_name, r.label AS author_role,
                       (SELECT e.id FROM "AHOMevaluacion_rino" e WHERE e.record_id = m.id) AS rino_id
                FROM "AHOMconsulta" m JOIN "AHOMcuenta" u ON u.id = m.author_id JOIN "AHOMrol" r ON r.id = u.role_id
                WHERE m.patient_id = :p ORDER BY m.created_at DESC""")
            .param("p", patientId).query(Rows.MAPPER).list();
    }

    public Map<String, Object> findRecord(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMconsulta\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public long insertRecord(long patientId, long authorId, String title, String diagnosis, String treatment,
                             String notes, String filePath, String fileName, String fileMime) {
        return jdbc.sql("""
                INSERT INTO "AHOMconsulta" (patient_id, author_id, title, diagnosis, treatment, notes,
                                             file_path, file_name, file_mime)
                VALUES (:p, :a, :t, :d, :tr, :n, :fp, :fn, :fm) RETURNING id""")
            .param("p", patientId).param("a", authorId).param("t", title).param("d", diagnosis)
            .param("tr", treatment).param("n", notes).param("fp", filePath).param("fn", fileName).param("fm", fileMime)
            .query(Long.class).single();
    }
}
