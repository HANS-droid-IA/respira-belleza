package pe.respirabelleza.portal;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/**
 * Patrón <b>Repository</b> de la página web: SOLO expone datos aptos para el público
 * (sin costos, sin stock exacto, sin historiales) y las citas del propio paciente.
 */
@Repository
public class PortalRepository {

    private final JdbcClient jdbc;

    public PortalRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /* ─────────────── Datos públicos ─────────────── */

    public Map<String, Object> stats() {
        return jdbc.sql("""
                SELECT (SELECT count(*) FROM "AHOMtratamiento" WHERE active) AS treatments,
                       (SELECT count(*) FROM "AHOMproducto" WHERE active AND sellable) AS products,
                       (SELECT count(*) FROM "AHOMcuenta" c JOIN "AHOMrol" r ON r.id = c.role_id
                         WHERE r.code = 'medico' AND c.active) AS doctors,
                       (SELECT count(DISTINCT patient_id) FROM "AHOMcita" WHERE status = 'atendida') AS patients_served""")
            .query(Rows.MAPPER).single();
    }

    public List<Map<String, Object>> treatments() {
        return jdbc.sql("""
                SELECT id, name, description, area, duration_min, price, requirements, featured
                FROM "AHOMtratamiento" WHERE active ORDER BY featured DESC, area, name""")
            .query(Rows.MAPPER).list();
    }

    public Map<String, Object> treatment(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMtratamiento\" WHERE id = :id AND active").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    /** Catálogo público: precio y disponibilidad, nunca el costo ni el stock exacto. */
    public List<Map<String, Object>> products(String q, String category) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, name, category, unit, sale_price,
                       (stock > 0) AS available, (stock > 0 AND stock <= min_stock) AS few_left
                FROM "AHOMproducto" WHERE active AND sellable AND sale_price > 0""");
        Map<String, Object> p = new HashMap<>();
        if (q != null && !q.isBlank()) { sql.append(" AND (name ILIKE :q OR category ILIKE :q)"); p.put("q", "%" + q.trim() + "%"); }
        if (category != null && !category.isBlank()) { sql.append(" AND category = :c"); p.put("c", category); }
        sql.append(" ORDER BY name LIMIT 400");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    public List<String> productCategories() {
        return jdbc.sql("""
                SELECT DISTINCT category FROM "AHOMproducto" WHERE active AND sellable AND sale_price > 0 ORDER BY 1""")
            .query(String.class).list();
    }

    public List<Map<String, Object>> doctors() {
        return jdbc.sql("""
                SELECT c.id, c.full_name, COALESCE(c.specialty, 'Médico especialista') AS specialty, c.bio
                FROM "AHOMcuenta" c JOIN "AHOMrol" r ON r.id = c.role_id
                WHERE r.code = 'medico' AND c.active ORDER BY c.full_name""")
            .query(Rows.MAPPER).list();
    }

    public boolean isActiveDoctor(long id) {
        return jdbc.sql("""
                SELECT count(*) FROM "AHOMcuenta" c JOIN "AHOMrol" r ON r.id = c.role_id
                WHERE c.id = :id AND r.code = 'medico' AND c.active""").param("id", id).query(Long.class).single() > 0;
    }

    /* ─────────────── Cuentas de pacientes ─────────────── */

    public Map<String, Object> accountByEmail(String email) {
        return jdbc.sql("SELECT * FROM \"AHOMportal\" WHERE lower(email) = lower(:e)").param("e", email)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public boolean accountExistsForPatient(long patientId) {
        return jdbc.sql("SELECT count(*) FROM \"AHOMportal\" WHERE patient_id = :p").param("p", patientId)
            .query(Long.class).single() > 0;
    }

    public Map<String, Object> patientByDni(String dni) {
        return jdbc.sql("SELECT * FROM \"AHOMpaciente\" WHERE dni = :d").param("d", dni)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public Map<String, Object> profile(long patientId) {
        return jdbc.sql("""
                SELECT p.id, p.dni, p.full_name, p.birth_date, p.phone, w.email, w.created_at
                FROM "AHOMpaciente" p JOIN "AHOMportal" w ON w.patient_id = p.id WHERE p.id = :p""")
            .param("p", patientId).query(Rows.MAPPER).optional().orElse(null);
    }

    public long insertPatient(String dni, String name, LocalDate birth, String phone, String email) {
        return jdbc.sql("""
                INSERT INTO "AHOMpaciente" (dni, full_name, birth_date, phone, email)
                VALUES (:d, :n, :b, :ph, :e) RETURNING id""")
            .param("d", dni).param("n", name).param("b", birth).param("ph", phone).param("e", email)
            .query(Long.class).single();
    }

    public long insertAccount(long patientId, String email, String hash) {
        return jdbc.sql("""
                INSERT INTO "AHOMportal" (patient_id, email, password_hash) VALUES (:p, :e, :h) RETURNING id""")
            .param("p", patientId).param("e", email).param("h", hash).query(Long.class).single();
    }

    public void loginFailed(long id, int attempts, OffsetDateTime lockedUntil) {
        jdbc.sql("UPDATE \"AHOMportal\" SET failed_attempts = :a, locked_until = :l WHERE id = :id")
            .param("a", attempts).param("l", lockedUntil).param("id", id).update();
    }

    public void resetPassword(long id, String hash) {
        jdbc.sql("UPDATE \"AHOMportal\" SET password_hash = :h, failed_attempts = 0, locked_until = NULL WHERE id = :id")
            .param("h", hash).param("id", id).update();
    }

    public void loginOk(long id) {
        jdbc.sql("UPDATE \"AHOMportal\" SET failed_attempts = 0, locked_until = NULL, last_login_at = now() WHERE id = :id")
            .param("id", id).update();
    }

    /* ─────────────── Citas del paciente ─────────────── */

    public List<Map<String, Object>> busy(long doctorId, LocalDate day) {
        return jdbc.sql("""
                SELECT start_at, end_at FROM "AHOMcita"
                WHERE doctor_id = :d AND start_at < :n AND end_at > :s AND status NOT IN ('cancelada', 'no_asistio')""")
            .param("d", doctorId).param("s", day.atStartOfDay()).param("n", day.plusDays(1).atStartOfDay())
            .query(Rows.MAPPER).list();
    }

    public long activeAppointments(long patientId, LocalDateTime now) {
        return jdbc.sql("""
                SELECT count(*) FROM "AHOMcita"
                WHERE patient_id = :p AND start_at >= :now AND status IN ('programada', 'confirmada')""")
            .param("p", patientId).param("now", now).query(Long.class).single();
    }

    public long insertAppointment(long patientId, long doctorId, String service, LocalDateTime start, LocalDateTime end) {
        return jdbc.sql("""
                INSERT INTO "AHOMcita" (patient_id, doctor_id, service, start_at, end_at, notes, source)
                VALUES (:p, :d, :s, :st, :en, 'Reservada desde la página web', 'web') RETURNING id""")
            .param("p", patientId).param("d", doctorId).param("s", service).param("st", start).param("en", end)
            .query(Long.class).single();
    }

    public List<Map<String, Object>> appointments(long patientId) {
        return jdbc.sql("""
                SELECT c.id, c.service, c.start_at, c.end_at, c.status, c.source, d.full_name AS doctor_name,
                       COALESCE(d.specialty, 'Médico especialista') AS doctor_specialty, t.price, t.requirements
                FROM "AHOMcita" c
                JOIN "AHOMcuenta" d ON d.id = c.doctor_id
                LEFT JOIN "AHOMtratamiento" t ON t.name = c.service
                WHERE c.patient_id = :p ORDER BY c.start_at DESC LIMIT 100""")
            .param("p", patientId).query(Rows.MAPPER).list();
    }

    public Map<String, Object> appointment(long id, long patientId) {
        return jdbc.sql("SELECT * FROM \"AHOMcita\" WHERE id = :id AND patient_id = :p").param("id", id).param("p", patientId)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public void cancel(long id) {
        jdbc.sql("UPDATE \"AHOMcita\" SET status = 'cancelada', updated_at = now(), "
                + "notes = COALESCE(notes, '') || ' · Cancelada por el paciente desde la web' WHERE id = :id")
            .param("id", id).update();
    }
}
