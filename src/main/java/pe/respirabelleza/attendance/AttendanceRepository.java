package pe.respirabelleza.attendance;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/** Marcaciones de ingreso / salida y reportes de horas. */
@Repository
public class AttendanceRepository {

    private final JdbcClient jdbc;

    public AttendanceRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public Map<String, Object> findById(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMasistencia\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public Map<String, Object> findOpen(long userId) {
        return jdbc.sql("SELECT * FROM \"AHOMasistencia\" WHERE user_id = :u AND check_out IS NULL")
            .param("u", userId).query(Rows.MAPPER).optional().orElse(null);
    }

    public long checkIn(long userId, LocalDate workDate, OffsetDateTime at, String notes) {
        return jdbc.sql("""
                INSERT INTO "AHOMasistencia" (user_id, work_date, check_in, notes)
                VALUES (:u, :d, :t, :n) RETURNING id""")
            .param("u", userId).param("d", workDate).param("t", at).param("n", notes)
            .query(Long.class).single();
    }

    /** Horas ya trabajadas ese día en jornadas cerradas (excluyendo una). */
    public double workedOnDate(long userId, LocalDate date, long excludeId) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(worked_hours), 0) FROM "AHOMasistencia"
                WHERE user_id = :u AND work_date = :d AND check_out IS NOT NULL AND id <> :x""")
            .param("u", userId).param("d", date).param("x", excludeId)
            .query(Double.class).single();
    }

    public void close(long id, OffsetDateTime checkIn, OffsetDateTime checkOut, double worked, double overtime) {
        jdbc.sql("""
                UPDATE "AHOMasistencia" SET check_in = :i, check_out = :o, worked_hours = :w, overtime_hours = :x
                WHERE id = :id""")
            .param("i", checkIn).param("o", checkOut).param("w", worked).param("x", overtime).param("id", id)
            .update();
    }

    public void correctOpen(long id, OffsetDateTime checkIn, String notes, long editor) {
        jdbc.sql("UPDATE \"AHOMasistencia\" SET check_in = :i, notes = :n, edited_by = :e WHERE id = :id")
            .param("i", checkIn).param("n", notes).param("e", editor).param("id", id).update();
    }

    public void markEdited(long id, String notes, long editor) {
        jdbc.sql("UPDATE \"AHOMasistencia\" SET notes = :n, edited_by = :e WHERE id = :id")
            .param("n", notes).param("e", editor).param("id", id).update();
    }

    public List<Map<String, Object>> list(Long userId, LocalDate from, LocalDate to) {
        StringBuilder sql = new StringBuilder("""
                SELECT a.*, u.full_name, r.label AS role_label
                FROM "AHOMasistencia" a JOIN "AHOMcuenta" u ON u.id = a.user_id JOIN "AHOMrol" r ON r.id = u.role_id
                WHERE 1=1""");
        Map<String, Object> p = new HashMap<>();
        if (userId != null) { sql.append(" AND a.user_id = :u"); p.put("u", userId); }
        if (from != null) { sql.append(" AND a.work_date >= :f"); p.put("f", from); }
        if (to != null) { sql.append(" AND a.work_date <= :t"); p.put("t", to); }
        sql.append(" ORDER BY a.check_in DESC LIMIT 500");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    /** Resumen de horas trabajadas y horas extra por trabajador activo. */
    public List<Map<String, Object>> overtimeReport(LocalDate from, LocalDate to) {
        return jdbc.sql("""
                SELECT u.id AS user_id, u.full_name, r.label AS role_label, u.shift_hours,
                       COUNT(a.id) AS days,
                       ROUND(COALESCE(SUM(a.worked_hours), 0), 2)   AS worked_hours,
                       ROUND(COALESCE(SUM(a.overtime_hours), 0), 2) AS overtime_hours
                FROM "AHOMcuenta" u JOIN "AHOMrol" r ON r.id = u.role_id
                LEFT JOIN "AHOMasistencia" a ON a.user_id = u.id AND a.check_out IS NOT NULL
                     AND a.work_date BETWEEN :f AND :t
                WHERE u.active
                GROUP BY u.id, u.full_name, r.label, u.shift_hours
                ORDER BY overtime_hours DESC, u.full_name""")
            .param("f", from).param("t", to)
            .query(Rows.MAPPER).list();
    }
}
