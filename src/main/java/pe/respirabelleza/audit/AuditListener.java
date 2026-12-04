package pe.respirabelleza.audit;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.common.Json;
import pe.respirabelleza.common.Rows;

/**
 * Observador que persiste cada evento de dominio en "AHOMauditoria"
 * (quién hizo qué, cuándo y desde qué IP). También expone la consulta.
 *
 * <p><b>PATRÓN SINGLETON (gestionado por Spring)</b> — equivalente a
 * {@code AuditoriaService} de EstéticaPlus.
 *
 * <p><b>Problema:</b> toda la aplicación debe escribir en UN único registro de auditoría,
 * con la misma lógica (truncado del detalle, IP, usuario), sin crear instancias por todos lados.
 *
 * <p><b>Solución:</b> en Spring cada {@code @Component} tiene alcance "singleton" por defecto:
 * el contenedor crea UNA sola instancia y la comparte con todos los servicios. No se escribe un
 * Singleton manual (constructor privado + {@code getInstance()}) porque sería redundante,
 * difícil de probar y quedaría fuera del manejo de transacciones de Spring.
 *
 * <p>Cada registro se guarda en una transacción NUEVA ({@code REQUIRES_NEW}) para que el rastro
 * (p. ej. un intento de venta rechazado o un login fallido) no se pierda aunque la operación
 * principal se revierta.
 */
@Component
public class AuditListener {

    private static final Logger log = LoggerFactory.getLogger(AuditListener.class);
    private final JdbcClient jdbc;

    public AuditListener(JdbcClient jdbc) { this.jdbc = jdbc; }

    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(DomainEvents.Event e) {
        try {
            String details = e.details() == null ? null : Json.write(e.details());
            if (details != null && details.length() > 2000) details = details.substring(0, 2000);
            jdbc.sql("""
                    INSERT INTO "AHOMauditoria" (user_id, action, entity, entity_id, details, ip)
                    VALUES (:user, :action, :entity, :entityId, :details, :ip)""")
                .param("user", e.actorId())
                .param("action", e.action())
                .param("entity", e.entity())
                .param("entityId", e.entityId())
                .param("details", details)
                .param("ip", e.ip())
                .update();
        } catch (RuntimeException ex) {
            // La auditoría nunca debe tumbar una operación de negocio.
            log.error("No se pudo registrar el evento de auditoría {}", e.action(), ex);
        }
    }

    /** Últimos eventos con el nombre del usuario. */
    public List<Map<String, Object>> latest(int limit) {
        return jdbc.sql("""
                SELECT l.*, u.full_name AS user_name
                FROM "AHOMauditoria" l LEFT JOIN "AHOMcuenta" u ON u.id = l.user_id
                ORDER BY l.id DESC LIMIT :limit""")
            .param("limit", limit)
            .query(Rows.MAPPER).list();
    }
}
