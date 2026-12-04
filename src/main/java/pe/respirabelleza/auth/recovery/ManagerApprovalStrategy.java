package pe.respirabelleza.auth.recovery;

import java.util.Map;

import org.springframework.stereotype.Component;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.auth.RecoveryRepository;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.user.UserRepository;

/**
 * Estrategia 2: solicitud de autorización al gerente. El gerente la aprueba
 * desde el sistema y recibe una contraseña temporal para entregarla en persona.
 */
@Component
public class ManagerApprovalStrategy implements RecoveryStrategy {

    private final UserRepository users;
    private final RecoveryRepository recovery;
    private final DomainEvents events;

    public ManagerApprovalStrategy(UserRepository users, RecoveryRepository recovery, DomainEvents events) {
        this.users = users;
        this.recovery = recovery;
        this.events = events;
    }

    @Override
    public String method() { return "gerente"; }

    @Override
    public String start(String identifier, String reason) {
        Map<String, Object> user = identifier == null ? null : users.findForAuth(identifier.trim());
        if (user != null && Rows.bool(user, "active")) {
            long id = Rows.id(user, "id");
            if (!recovery.hasPending(id)) {
                String r = reason == null ? null : reason.substring(0, Math.min(reason.length(), 300));
                long reqId = recovery.insertRequest(id, r);
                events.publish("recovery.requested", id, "AHOMrecuperacion", reqId);
            }
        }
        return "Solicitud enviada. El gerente revisará tu caso y te entregará una contraseña temporal.";
    }
}
