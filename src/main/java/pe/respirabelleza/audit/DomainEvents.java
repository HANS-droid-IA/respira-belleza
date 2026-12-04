package pe.respirabelleza.audit;

import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Publicador de eventos de dominio.
 *
 * <p>Patrón <b>Observer (publish/subscribe)</b>: los servicios anuncian lo que
 * ocurrió ("user.created", "auth.locked"...) sin saber quién escucha. La
 * auditoría ({@link AuditListener}) y futuras alertas se suscriben aparte, lo
 * que desacopla las responsabilidades transversales de la lógica de negocio.
 */
@Component
public class DomainEvents {

    /**
     * Evento de dominio inmutable.
     *
     * @param action   nombre del evento ("appointment.created")
     * @param actorId  usuario que lo provocó (puede ser null)
     * @param entity   tabla/entidad afectada
     * @param entityId id afectado
     * @param details  datos adicionales (se guardan como JSON)
     * @param ip       IP de origen
     */
    public record Event(String action, Long actorId, String entity, Long entityId,
                        Map<String, Object> details, String ip) { }

    private final ApplicationEventPublisher publisher;

    public DomainEvents(ApplicationEventPublisher publisher) { this.publisher = publisher; }

    public void publish(String action, Long actorId, String entity, Long entityId) {
        publish(action, actorId, entity, entityId, null);
    }

    public void publish(String action, Long actorId, String entity, Long entityId, Map<String, Object> details) {
        publisher.publishEvent(new Event(action, actorId, entity, entityId, details, currentIp()));
    }

    /** IP de la petición en curso (si la hay), sin obligar a los servicios a recibirla. */
    private static String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getRemoteAddr();
        }
        return null;
    }
}
