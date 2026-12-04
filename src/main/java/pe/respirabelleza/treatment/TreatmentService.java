package pe.respirabelleza.treatment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.security.AuthUser;

/**
 * Tratamientos ("AHOMtratamiento"), portados de EstéticaPlus. La agenda los usa
 * como lista de servicios: al elegir uno se propone su duración.
 */
@Service
public class TreatmentService {

    private static final List<String> AREAS = List.of("estetica", "cirugia", "orl");

    private final JdbcClient jdbc;
    private final DomainEvents events;

    public TreatmentService(JdbcClient jdbc, DomainEvents events) {
        this.jdbc = jdbc;
        this.events = events;
    }

    public List<Map<String, Object>> list(boolean includeInactive) {
        return jdbc.sql("SELECT * FROM \"AHOMtratamiento\"" + (includeInactive ? "" : " WHERE active")
                + " ORDER BY area, name").query(Rows.MAPPER).list();
    }

    public Map<String, Object> get(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMtratamiento\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElseThrow(() -> AppException.notFound("Tratamiento no encontrado"));
    }

    public Map<String, Object> create(Body b, AuthUser me) {
        b.require("name", "duration_min", "price");
        Map<String, Object> v = validate(b, true);
        if (exists(Rows.str(v, "name"), null)) throw AppException.conflict("Ya existe un tratamiento con ese nombre");
        long id = jdbc.sql("""
                INSERT INTO "AHOMtratamiento" (name, description, area, duration_min, price, requirements)
                VALUES (:name, :description, :area, :duration_min, :price, :requirements) RETURNING id""")
            .params(v).query(Long.class).single();
        events.publish("treatment.created", me.id(), "AHOMtratamiento", id, Map.of("name", v.get("name")));
        return get(id);
    }

    public Map<String, Object> update(long id, Body b, AuthUser me) {
        get(id);
        Map<String, Object> v = validate(b, false);
        if (b.present("active")) v.put("active", Boolean.TRUE.equals(b.bool("active")));
        if (v.containsKey("name") && exists(Rows.str(v, "name"), id)) throw AppException.conflict("Ya existe un tratamiento con ese nombre");
        if (v.isEmpty()) return get(id);
        List<String> sets = new ArrayList<>();
        v.keySet().forEach(k -> sets.add(k + " = :" + k));          // claves de lista blanca (validate)
        Map<String, Object> p = new HashMap<>(v);
        p.put("id", id);
        jdbc.sql("UPDATE \"AHOMtratamiento\" SET " + String.join(", ", sets) + ", updated_at = now() WHERE id = :id")
            .params(p).update();
        Map<String, Object> det = new HashMap<>();
        v.forEach((k, val) -> det.put(k, String.valueOf(val)));
        events.publish("treatment.updated", me.id(), "AHOMtratamiento", id, det);
        return get(id);
    }

    private boolean exists(String name, Long exceptId) {
        return jdbc.sql("SELECT count(*) FROM \"AHOMtratamiento\" WHERE lower(name) = lower(:n) AND id <> :id")
            .param("n", name).param("id", exceptId == null ? -1 : exceptId).query(Long.class).single() > 0;
    }

    /** Valida y devuelve SOLO columnas permitidas. */
    private static Map<String, Object> validate(Body b, boolean creating) {
        Map<String, Object> v = new HashMap<>();
        if (b.has("name")) v.put("name", b.str("name", 120));
        if (creating || b.present("description")) v.put("description", b.str("description", 500));
        if (creating || b.present("requirements")) v.put("requirements", b.str("requirements", 1000));
        if (creating || b.has("area")) {
            String area = b.has("area") ? b.str("area") : "estetica";
            if (!AREAS.contains(area)) throw AppException.badRequest("Área inválida (estetica, cirugia u orl)", "VALIDATION");
            v.put("area", area);
        }
        if (b.has("duration_min")) {
            double d = b.num("duration_min");
            if (d < 10 || d > 480) throw AppException.badRequest("La duración debe estar entre 10 y 480 minutos", "VALIDATION");
            v.put("duration_min", (int) d);
        }
        if (b.has("price")) {
            double pr = b.num("price");
            if (pr <= 0 || pr > 100_000) throw AppException.badRequest("El precio debe ser mayor que cero", "VALIDATION");
            v.put("price", Math.round(pr * 100) / 100.0);
        }
        return v;
    }
}
