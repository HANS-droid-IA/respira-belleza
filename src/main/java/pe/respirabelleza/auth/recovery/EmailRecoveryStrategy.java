package pe.respirabelleza.auth.recovery;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;

import org.springframework.stereotype.Component;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.auth.MailService;
import pe.respirabelleza.auth.RecoveryCodeService;
import pe.respirabelleza.auth.RecoveryRepository;
import pe.respirabelleza.auth.TokenHash;
import pe.respirabelleza.common.ClinicClock;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;
import pe.respirabelleza.user.UserRepository;

/** Estrategia 1: código de 6 dígitos al correo registrado (vence en 15 min, máx. 5 intentos, un solo uso). */
@Component
public class EmailRecoveryStrategy implements RecoveryStrategy {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final RecoveryRepository recovery;
    private final MailService mail;
    private final AppProperties props;
    private final ClinicClock clock;
    private final DomainEvents events;

    private final RecoveryCodeService codes;

    public EmailRecoveryStrategy(UserRepository users, RecoveryRepository recovery, MailService mail,
                                 AppProperties props, ClinicClock clock, DomainEvents events, RecoveryCodeService codes) {
        this.codes = codes;
        this.users = users;
        this.recovery = recovery;
        this.mail = mail;
        this.props = props;
        this.clock = clock;
        this.events = events;
    }

    @Override
    public String method() { return "email"; }

    @Override
    public String start(String identifier, String reason) {
        Map<String, Object> user = identifier == null ? null : users.findForAuth(identifier.trim());
        if (user != null && Rows.bool(user, "active")) {
            long id = Rows.id(user, "id");
            codes.issue("personal", id, Rows.str(user, "email"), Rows.str(user, "full_name"), false);
            events.publish("recovery.code_sent", id, "AHOMcuenta", id, Map.of("motivo", "solicitud"));
        }
        // Mismo mensaje exista o no la cuenta (no se revela qué usuarios existen).
        return "Si los datos son correctos, te enviamos un código de 6 dígitos a tu correo registrado. Vence en "
                + props.resetTokenMinutes() + " minutos.";
    }
}
