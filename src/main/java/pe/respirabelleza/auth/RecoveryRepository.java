package pe.respirabelleza.auth;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/**
 * Datos de recuperación de contraseña: tokens del correo (solo su hash
 * SHA-256) y solicitudes de autorización al gerente.
 */
@Repository
public class RecoveryRepository {

    private final JdbcClient jdbc;

    public RecoveryRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /* ───────── Tokens del correo ───────── */

    public void invalidateTokens(long userId) {
        jdbc.sql("UPDATE \"AHOMtoken\" SET used = TRUE WHERE user_id = :u AND NOT used")
            .param("u", userId).update();
    }

    public void insertToken(long userId, String tokenHash, OffsetDateTime expiresAt) {
        jdbc.sql("INSERT INTO \"AHOMtoken\" (user_id, token_hash, expires_at) VALUES (:u, :h, :e)")
            .param("u", userId).param("h", tokenHash).param("e", expiresAt).update();
    }

    /**
     * Marca el token como usado y devuelve su usuario, en una sola sentencia
     * atómica (evita que el mismo enlace se use dos veces en paralelo).
     */
    public Long consumeToken(String tokenHash) {
        return jdbc.sql("""
                UPDATE "AHOMtoken" SET used = TRUE
                WHERE token_hash = :h AND NOT used AND expires_at > now()
                RETURNING user_id""")
            .param("h", tokenHash).query(Long.class).optional().orElse(null);
    }

    /* ───────── Solicitudes al gerente ───────── */

    public boolean hasPending(long userId) {
        return jdbc.sql("SELECT count(*) FROM \"AHOMrecuperacion\" WHERE user_id = :u AND status = 'pendiente'")
            .param("u", userId).query(Long.class).single() > 0;
    }

    public long insertRequest(long userId, String reason) {
        return jdbc.sql("INSERT INTO \"AHOMrecuperacion\" (user_id, reason) VALUES (:u, :r) RETURNING id")
            .param("u", userId).param("r", reason).query(Long.class).single();
    }

    public Map<String, Object> findRequest(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMrecuperacion\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public void resolveRequest(long id, String status, long reviewerId) {
        jdbc.sql("UPDATE \"AHOMrecuperacion\" SET status = :s, reviewed_by = :r, reviewed_at = now() WHERE id = :id")
            .param("s", status).param("r", reviewerId).param("id", id).update();
    }

    public List<Map<String, Object>> listRequests(String status) {
        boolean all = status == null || status.isBlank();
        return jdbc.sql("""
                SELECT rr.*, u.full_name, u.username, u.email, r.label AS role_label, rv.full_name AS reviewer_name
                FROM "AHOMrecuperacion" rr
                JOIN "AHOMcuenta" u ON u.id = rr.user_id
                JOIN "AHOMrol" r ON r.id = u.role_id
                LEFT JOIN "AHOMcuenta" rv ON rv.id = rr.reviewed_by
                """ + (all ? "" : "WHERE rr.status = :s ") + "ORDER BY rr.created_at DESC LIMIT 200")
            .params(all ? Map.of() : Map.of("s", status))
            .query(Rows.MAPPER).list();
    }
}
