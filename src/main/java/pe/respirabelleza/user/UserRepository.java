package pe.respirabelleza.user;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/**
 * Acceso a datos de usuarios y roles.
 *
 * <p>Patrón <b>Repository</b>: los servicios nunca escriben SQL. Todas las
 * consultas usan parámetros con nombre (prevención de inyección SQL) y la
 * proyección pública nunca incluye {@code password_hash}.
 */
@Repository
public class UserRepository {

    /** Columnas públicas + rol (sin el hash de la contraseña). */
    private static final String PUBLIC_SELECT = """
            SELECT u.id, u.username, u.email, u.dni, u.full_name, u.shift_hours, u.specialty, u.active,
                   u.failed_attempts, u.locked_at, u.must_change_password, u.last_login_at, u.created_at,
                   r.code AS role, r.label AS role_label, r.level AS role_level
            FROM "AHOMcuenta" u JOIN "AHOMrol" r ON r.id = u.role_id""";

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** Para autenticar: incluye el hash. Busca por usuario o correo, sin distinguir mayúsculas. */
    public Map<String, Object> findForAuth(String usernameOrEmail) {
        return jdbc.sql("""
                SELECT u.*, r.code AS role, r.level AS role_level
                FROM "AHOMcuenta" u JOIN "AHOMrol" r ON r.id = u.role_id
                WHERE lower(u.username) = lower(:v) OR lower(u.email) = lower(:v)""")
            .param("v", usernameOrEmail)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public Map<String, Object> findPublicById(long id) {
        return jdbc.sql(PUBLIC_SELECT + " WHERE u.id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public String passwordHash(long id) {
        return jdbc.sql("SELECT password_hash FROM \"AHOMcuenta\" WHERE id = :id").param("id", id)
            .query(String.class).single();
    }

    public boolean usernameOrEmailExists(String username, String email) {
        return jdbc.sql("SELECT count(*) FROM \"AHOMcuenta\" WHERE lower(username) = lower(:u) OR lower(email) = lower(:e)")
            .param("u", username).param("e", email).query(Long.class).single() > 0;
    }

    /**
     * Busca otro usuario que ya tenga ese dato (para avisar de perfiles duplicados).
     * {@code field} viene de una lista blanca, nunca del cliente.
     */
    public Map<String, Object> findDuplicate(String field, String value, Long exceptId) {
        String col = switch (field) {
            case "username" -> "lower(username) = lower(:v)";
            case "email" -> "lower(email) = lower(:v)";
            case "dni" -> "dni = :v";
            default -> throw new IllegalArgumentException(field);
        };
        return jdbc.sql("SELECT id, username, full_name, active FROM \"AHOMcuenta\" WHERE " + col + " AND id <> :x LIMIT 1")
            .param("v", value).param("x", exceptId == null ? -1 : exceptId)
            .query(pe.respirabelleza.common.Rows.MAPPER).optional().orElse(null);
    }

    /** Gerentes activos (para no dejar la clínica sin ninguno). */
    public long activeManagers() {
        return jdbc.sql("""
                SELECT count(*) FROM "AHOMcuenta" u JOIN "AHOMrol" r ON r.id = u.role_id
                WHERE r.code = 'gerente' AND u.active""").query(Long.class).single();
    }

    public Long findIdByEmail(String email) {
        return jdbc.sql("SELECT id FROM \"AHOMcuenta\" WHERE lower(email) = lower(:e)").param("e", email)
            .query(Long.class).optional().orElse(null);
    }

    public List<Map<String, Object>> list(String role, String search) {
        StringBuilder sql = new StringBuilder(PUBLIC_SELECT).append(" WHERE 1=1");
        Map<String, Object> p = new HashMap<>();
        if (role != null && !role.isBlank()) { sql.append(" AND r.code = :role"); p.put("role", role); }
        if (search != null && !search.isBlank()) {
            sql.append(" AND (u.full_name ILIKE :q OR u.username ILIKE :q)");
            p.put("q", "%" + search.trim() + "%");
        }
        sql.append(" ORDER BY r.level DESC, u.full_name");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    public List<Map<String, Object>> activeByRole(String roleCode) {
        return jdbc.sql(PUBLIC_SELECT + " WHERE r.code = :r AND u.active ORDER BY u.full_name")
            .param("r", roleCode).query(Rows.MAPPER).list();
    }

    public List<Map<String, Object>> roles() {
        return jdbc.sql("SELECT code, label, level FROM \"AHOMrol\" ORDER BY level DESC").query(Rows.MAPPER).list();
    }

    public long count() {
        return jdbc.sql("SELECT count(*) FROM \"AHOMcuenta\"").query(Long.class).single();
    }

    public long insert(String username, String email, String fullName, String role, double shiftHours,
                       String passwordHash, boolean mustChange, Long createdBy) {
        return jdbc.sql("""
                INSERT INTO "AHOMcuenta" (username, email, full_name, role_id, shift_hours, password_hash,
                                   must_change_password, created_by)
                VALUES (:u, :e, :n, (SELECT id FROM "AHOMrol" WHERE code = :r), :s, :h, :m, :c)
                RETURNING id""")
            .param("u", username).param("e", email).param("n", fullName).param("r", role)
            .param("s", shiftHours).param("h", passwordHash).param("m", mustChange).param("c", createdBy)
            .query(Long.class).single();
    }

    /**
     * Actualización parcial con lista blanca de columnas: solo se escriben las
     * claves permitidas, nunca nombres de columna que vengan del cliente.
     */
    public void update(long id, Map<String, Object> changes) {
        List<String> allowed = List.of("email", "dni", "full_name", "shift_hours", "specialty", "active", "failed_attempts",
                "locked_at", "must_change_password", "password_hash", "last_login_at");
        List<String> sets = new ArrayList<>();
        Map<String, Object> p = new HashMap<>();
        for (var e : changes.entrySet()) {
            if (e.getKey().equals("role")) {
                sets.add("role_id = (SELECT id FROM \"AHOMrol\" WHERE code = :role)");
                p.put("role", e.getValue());
            } else if (allowed.contains(e.getKey())) {
                sets.add(e.getKey() + " = :" + e.getKey());
                p.put(e.getKey(), e.getValue());
            }
        }
        if (sets.isEmpty()) return;
        sets.add("updated_at = now()");
        p.put("id", id);
        jdbc.sql("UPDATE \"AHOMcuenta\" SET " + String.join(", ", sets) + " WHERE id = :id").params(p).update();
    }
}
