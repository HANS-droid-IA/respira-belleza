package pe.respirabelleza.notification;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/** Patrón Repository de "AHOMnotificacion" y de los datos que necesita cada aviso. */
@Repository
public class NotificationRepository {

    private final JdbcClient jdbc;

    public NotificationRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * Registra el aviso. Devuelve {@code null} si ya existía (misma bienvenida o mismo aviso de la misma cita
     * por el mismo canal): los índices únicos de V8 impiden mensajes duplicados.
     */
    public Long insert(Long patientId, Long accountId, Long appointmentId, String kind, String channel,
                       String destination, String subject, String body, String status) {
        return jdbc.sql("""
                INSERT INTO "AHOMnotificacion" (patient_id, account_id, appointment_id, kind, channel, destination,
                                                subject, body, status, sent_at)
                VALUES (:p, :a, :c, :k, :ch, :d, :s, :b, :st, CASE WHEN :st = 'simulado' THEN now() END)
                ON CONFLICT DO NOTHING RETURNING id""")
            .param("p", patientId).param("a", accountId).param("c", appointmentId).param("k", kind).param("ch", channel)
            .param("d", destination).param("s", subject).param("b", body).param("st", status)
            .query(Long.class).optional().orElse(null);
    }


    /** Toma el aviso para enviarlo (pendiente o error → pendiente) y cuenta el intento; false si ya se envió. */
    public boolean claim(long id) {
        return jdbc.sql("""
                UPDATE "AHOMnotificacion" SET status = 'pendiente', attempts = attempts + 1
                WHERE id = :id AND status IN ('pendiente', 'error')""").param("id", id).update() == 1;
    }

    public void markSent(long id) {
        jdbc.sql("UPDATE \"AHOMnotificacion\" SET status = 'enviado', sent_at = now(), error = NULL WHERE id = :id")
            .param("id", id).update();
    }

    public void markError(long id, String error) {
        jdbc.sql("UPDATE \"AHOMnotificacion\" SET status = 'error', error = :e WHERE id = :id")
            .param("e", error == null ? null : error.length() > 300 ? error.substring(0, 300) : error).param("id", id).update();
    }

    public Map<String, Object> find(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMnotificacion\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public Map<String, Object> patient(long id) {
        return jdbc.sql("SELECT id, dni, full_name, email, phone FROM \"AHOMpaciente\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public Map<String, Object> appointment(long id) {
        return jdbc.sql("""
                SELECT c.id, c.patient_id, c.service, c.start_at, c.end_at, c.status, c.source,
                       d.full_name AS doctor_name, COALESCE(d.specialty, 'Médico especialista') AS doctor_specialty,
                       t.price, t.requirements
                FROM "AHOMcita" c JOIN "AHOMcuenta" d ON d.id = c.doctor_id
                LEFT JOIN "AHOMtratamiento" t ON t.name = c.service WHERE c.id = :id""")
            .param("id", id).query(Rows.MAPPER).optional().orElse(null);
    }

    public List<Map<String, Object>> byPatient(long patientId) {
        return jdbc.sql("""
                SELECT id, kind, channel, destination, subject, body, status, created_at, sent_at
                FROM "AHOMnotificacion" WHERE patient_id = :p ORDER BY created_at DESC, id DESC LIMIT 100""")
            .param("p", patientId).query(Rows.MAPPER).list();
    }

    public List<Map<String, Object>> list(String status, String channel, String kind) {
        StringBuilder sql = new StringBuilder("""
                SELECT n.id, n.kind, n.channel, n.destination, n.subject, n.body, n.status, n.error, n.created_at, n.sent_at,
                       n.attempts,
                       COALESCE(p.full_name, c.full_name) AS recipient, n.appointment_id
                FROM "AHOMnotificacion" n
                LEFT JOIN "AHOMpaciente" p ON p.id = n.patient_id
                LEFT JOIN "AHOMcuenta" c ON c.id = n.account_id WHERE TRUE""");
        Map<String, Object> p = new HashMap<>();
        if (status != null && !status.isBlank()) { sql.append(" AND n.status = :s"); p.put("s", status); }
        if (channel != null && !channel.isBlank()) { sql.append(" AND n.channel = :c"); p.put("c", channel); }
        if (kind != null && !kind.isBlank()) { sql.append(" AND n.kind = :k"); p.put("k", kind); }
        sql.append(" ORDER BY n.created_at DESC, n.id DESC LIMIT 300");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    public Map<String, Object> stats() {
        return jdbc.sql("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE status = 'enviado')  AS enviados,
                       count(*) FILTER (WHERE status = 'simulado') AS simulados,
                       count(*) FILTER (WHERE status = 'error')    AS errores,
                       count(*) FILTER (WHERE status = 'pendiente') AS pendientes
                FROM "AHOMnotificacion" WHERE created_at > now() - interval '30 days'""").query(Rows.MAPPER).single();
    }
}
