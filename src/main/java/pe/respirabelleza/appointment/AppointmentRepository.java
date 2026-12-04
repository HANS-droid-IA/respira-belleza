package pe.respirabelleza.appointment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/** Agenda de citas. */
@Repository
public class AppointmentRepository {

    private final JdbcClient jdbc;

    public AppointmentRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public Map<String, Object> findById(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMcita\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    /** ¿El médico tiene otra cita activa que se cruza con [inicio, fin)? */
    public boolean overlaps(long doctorId, LocalDateTime start, LocalDateTime end, long excludeId) {
        return jdbc.sql("""
                SELECT count(*) FROM "AHOMcita"
                WHERE doctor_id = :d AND id <> :x AND status NOT IN ('cancelada', 'no_asistio')
                  AND tsrange(start_at, end_at) && tsrange(:s, :e)""")
            .param("d", doctorId).param("x", excludeId).param("s", start).param("e", end)
            .query(Long.class).single() > 0;
    }

    public List<Map<String, Object>> list(LocalDate from, LocalDate to, Long doctorId, String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT a.*, p.full_name AS patient_name, p.dni AS patient_dni, d.full_name AS doctor_name
                FROM "AHOMcita" a
                JOIN "AHOMpaciente" p ON p.id = a.patient_id
                JOIN "AHOMcuenta" d ON d.id = a.doctor_id
                WHERE 1=1""");
        Map<String, Object> p = new HashMap<>();
        if (from != null) { sql.append(" AND a.start_at >= :f"); p.put("f", from.atStartOfDay()); }
        if (to != null) { sql.append(" AND a.start_at < :t"); p.put("t", to.plusDays(1).atStartOfDay()); }
        if (doctorId != null) { sql.append(" AND a.doctor_id = :d"); p.put("d", doctorId); }
        if (status != null && !status.isBlank()) { sql.append(" AND a.status = :s"); p.put("s", status); }
        sql.append(" ORDER BY a.start_at LIMIT 1000");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    public long insert(long patientId, long doctorId, String service, LocalDateTime start, LocalDateTime end,
                       String notes, long createdBy) {
        return jdbc.sql("""
                INSERT INTO "AHOMcita" (patient_id, doctor_id, service, start_at, end_at, notes, created_by)
                VALUES (:p, :d, :sv, :s, :e, :n, :c) RETURNING id""")
            .param("p", patientId).param("d", doctorId).param("sv", service).param("s", start)
            .param("e", end).param("n", notes).param("c", createdBy)
            .query(Long.class).single();
    }

    /** Actualización parcial con lista blanca de columnas. */
    public void update(long id, Map<String, Object> changes) {
        List<String> allowed = List.of("doctor_id", "service", "start_at", "end_at", "status", "notes");
        List<String> sets = new ArrayList<>();
        Map<String, Object> p = new HashMap<>();
        changes.forEach((k, v) -> {
            if (allowed.contains(k)) { sets.add(k + " = :" + k); p.put(k, v); }
        });
        if (sets.isEmpty()) return;
        sets.add("updated_at = now()");
        p.put("id", id);
        jdbc.sql("UPDATE \"AHOMcita\" SET " + String.join(", ", sets) + " WHERE id = :id").params(p).update();
    }

    public void delete(long id) {
        jdbc.sql("DELETE FROM \"AHOMcita\" WHERE id = :id").param("id", id).update();
    }
}
