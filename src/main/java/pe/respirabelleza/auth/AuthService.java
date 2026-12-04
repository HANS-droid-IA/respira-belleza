package pe.respirabelleza.auth;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.auth.recovery.RecoveryContext;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.ClinicClock;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;
import pe.respirabelleza.config.Roles;
import pe.respirabelleza.security.AuthUser;
import pe.respirabelleza.security.JwtService;
import pe.respirabelleza.user.UserRepository;

/**
 * Autenticación, bloqueo por intentos y recuperación de acceso.
 *
 * <ul>
 *   <li>Contraseñas con BCrypt (factor 12).</li>
 *   <li>Al 4.º intento fallido (app.max-login-attempts) la cuenta se bloquea y el cliente muestra
 *       el diálogo de recuperación (correo o permiso del gerente).</li>
 *   <li>Sesión con JWT firmado de vida limitada.</li>
 * </ul>
 */
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final RecoveryRepository recovery;
    private final RecoveryContext recoveryContext;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AppProperties props;
    private final ClinicClock clock;
    private final DomainEvents events;
    /** Hash ficticio para igualar tiempos cuando el usuario no existe (anti timing-attack). */
    private final String dummyHash;
    private final RecoveryCodeService codes;

    public AuthService(UserRepository users, RecoveryRepository recovery, RecoveryContext recoveryContext,
                       PasswordEncoder encoder, JwtService jwt, AppProperties props, ClinicClock clock,
                       DomainEvents events, RecoveryCodeService codes) {
        this.codes = codes;
        this.users = users;
        this.recovery = recovery;
        this.recoveryContext = recoveryContext;
        this.encoder = encoder;
        this.jwt = jwt;
        this.props = props;
        this.clock = clock;
        this.events = events;
        this.dummyHash = encoder.encode("dummy-password-respira");
    }

    /**
     * Inicia sesión. No es transaccional a propósito: el aumento del contador
     * de intentos debe guardarse aunque luego se lance el error.
     */
    public Map<String, Object> login(String identifier, String password) {
        int max = props.maxLoginAttempts();
        String pwd = password == null ? "" : password;
        Map<String, Object> user = identifier == null || identifier.isBlank() ? null : users.findForAuth(identifier.trim());

        if (user == null) {
            encoder.matches(pwd, dummyHash);
            throw AppException.unauthorized("Usuario o contraseña incorrectos.", "INVALID_CREDENTIALS");
        }
        long id = Rows.id(user, "id");
        if (!Rows.bool(user, "active")) {
            throw new AppException(403, "ACCOUNT_DISABLED", "Tu cuenta está desactivada. Contacta a gerencia.");
        }
        if (user.get("locked_at") != null) {
            // Ya bloqueada: se le recuerda usar el código que llegó a su correo (o pedir uno nuevo).
            throw new AppException(423, "ACCOUNT_LOCKED",
                    "Tu cuenta está bloqueada. Ingresa el código de 6 dígitos que enviamos a tu correo o solicita uno nuevo.",
                    Map.of("recoveryMethods", List.of("email", "gerente"), "codeSentTo", RecoveryCodeService.mask(Rows.str(user, "email"))));
        }

        if (!encoder.matches(pwd, Rows.str(user, "password_hash"))) {
            int attempts = ((Number) user.get("failed_attempts")).intValue() + 1;
            if (attempts >= max) {
                users.update(id, Map.of("failed_attempts", attempts, "locked_at", clock.now()));
                events.publish("auth.locked", id, "AHOMcuenta", id);
                // Requisito: al bloquearse llega automáticamente un código de recuperación al correo.
                RecoveryCodeService.Envio envio = codes.issue("personal", id, Rows.str(user, "email"), Rows.str(user, "full_name"), true);
                events.publish("recovery.code_sent", id, "AHOMcuenta", id, Map.of("motivo", "bloqueo"));
                throw locked(max, envio);
            }
            users.update(id, Map.of("failed_attempts", attempts));
            events.publish("auth.failed", id, "AHOMcuenta", id, Map.of("attempts", attempts));
            throw new AppException(401, "INVALID_CREDENTIALS",
                    "Usuario o contraseña incorrectos. Te quedan " + (max - attempts) + " intento(s).",
                    Map.of("remainingAttempts", max - attempts));
        }

        users.update(id, Map.of("failed_attempts", 0, "last_login_at", clock.now()));
        events.publish("auth.login", id, "AHOMcuenta", id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", jwt.issue(id, Rows.str(user, "role")));
        out.put("user", profile(id));
        return out;
    }

    private static AppException locked(int max, RecoveryCodeService.Envio envio) {
        Map<String, Object> extra = new LinkedHashMap<>(envio.asMap());
        extra.put("recoveryMethods", List.of("email", "gerente"));
        return new AppException(423, "ACCOUNT_LOCKED",
                "Llegaste al intento " + max + " fallido y tu cuenta fue bloqueada. Te enviamos un código de 6 dígitos a "
                        + envio.correo() + " para crear una nueva contraseña.", extra);
    }

    /** Perfil público + permisos (el frontend arma el menú con ellos). */
    public Map<String, Object> profile(long userId) {
        Map<String, Object> u = users.findPublicById(userId);
        if (u == null) throw AppException.notFound("Usuario no encontrado");
        Roles.Role r = Roles.Role.of(Rows.str(u, "role"));
        Map<String, Object> out = new LinkedHashMap<>(u);
        out.put("permissions", r == null ? List.of() : List.copyOf(r.permissions()));
        return out;
    }

    /** Cambio de contraseña estando autenticado. */
    public void changePassword(AuthUser me, String current, String next) {
        String hash = users.passwordHash(me.id());
        if (current == null || !encoder.matches(current, hash)) {
            throw AppException.badRequest("La contraseña actual no es correcta.");
        }
        Body.assertStrongPassword(next);
        if (encoder.matches(next, hash)) throw AppException.badRequest("La nueva contraseña debe ser distinta de la actual.");
        users.update(me.id(), Map.of("password_hash", encoder.encode(next), "must_change_password", false));
        events.publish("auth.password_changed", me.id(), "AHOMcuenta", me.id());
    }

    /* ─────────────────────── Recuperación ─────────────────────── */

    public String startRecovery(String method, String identifier, String reason) {
        return recoveryContext.start(method, identifier, reason);
    }

    /** Restablece con el token del correo y desbloquea la cuenta. */
    @Transactional
    public void resetWithToken(String token, String newPassword) {
        Body.assertStrongPassword(newPassword);
        Long userId = token == null || token.isBlank() ? null : recovery.consumeToken(TokenHash.sha256(token.trim()));
        if (userId == null) throw AppException.badRequest("El enlace no es válido o ya expiró. Solicita uno nuevo.", "TOKEN_EXPIRED");
        Map<String, Object> ch = new HashMap<>();
        ch.put("password_hash", encoder.encode(newPassword));
        ch.put("failed_attempts", 0);
        ch.put("locked_at", null);
        ch.put("must_change_password", false);
        users.update(userId, ch);
        events.publish("recovery.reset_done", userId, "AHOMcuenta", userId);
    }

    /**
     * Restablece con el código de 6 dígitos del correo y desbloquea la cuenta.
     * No revierte la transacción ante un código incorrecto: el intento fallido debe quedar contado.
     */
    @Transactional(noRollbackFor = AppException.class)
    public void resetWithCode(String identifier, String code, String newPassword) {
        Body.assertStrongPassword(newPassword);
        Map<String, Object> user = identifier == null || identifier.isBlank() ? null : users.findForAuth(identifier.trim());
        if (user == null || !Rows.bool(user, "active")) {
            throw AppException.badRequest("El código no es válido o ya venció. Solicita uno nuevo.", "CODE_EXPIRED");
        }
        long id = Rows.id(user, "id");
        codes.verify("personal", id, code);
        Map<String, Object> ch = new HashMap<>();
        ch.put("password_hash", encoder.encode(newPassword));
        ch.put("failed_attempts", 0);
        ch.put("locked_at", null);
        ch.put("must_change_password", false);
        users.update(id, ch);
        recovery.invalidateTokens(id);
        events.publish("recovery.code_reset_done", id, "AHOMcuenta", id);
    }

    public List<Map<String, Object>> listRecoveryRequests(String status) {
        return recovery.listRequests(status);
    }

    /**
     * El gerente aprueba: se genera una contraseña temporal (debe cambiarse al
     * entrar) y se desbloquea la cuenta.
     */
    @Transactional
    public Map<String, Object> approveRecovery(long requestId, AuthUser actor) {
        Map<String, Object> req = recovery.findRequest(requestId);
        if (req == null || !"pendiente".equals(req.get("status"))) throw AppException.notFound("Solicitud no encontrada o ya resuelta");
        long userId = Rows.id(req, "user_id");
        if (userId == actor.id()) throw AppException.forbidden("No puedes aprobar tu propia solicitud");

        // Cumple la política: mayúscula (R), minúscula (b), números y 8 hex aleatorios.
        String temp = "Rb" + (1000 + RANDOM.nextInt(9000)) + String.format("%08x", RANDOM.nextInt());
        Map<String, Object> ch = new HashMap<>();
        ch.put("password_hash", encoder.encode(temp));
        ch.put("failed_attempts", 0);
        ch.put("locked_at", null);
        ch.put("must_change_password", true);
        users.update(userId, ch);
        recovery.resolveRequest(requestId, "aprobada", actor.id());
        events.publish("recovery.approved", actor.id(), "AHOMcuenta", userId);
        return Map.of("tempPassword", temp);
    }

    @Transactional
    public void rejectRecovery(long requestId, AuthUser actor) {
        Map<String, Object> req = recovery.findRequest(requestId);
        if (req == null || !"pendiente".equals(req.get("status"))) throw AppException.notFound("Solicitud no encontrada o ya resuelta");
        recovery.resolveRequest(requestId, "rechazada", actor.id());
        events.publish("recovery.rejected", actor.id(), "AHOMrecuperacion", requestId);
    }

}
