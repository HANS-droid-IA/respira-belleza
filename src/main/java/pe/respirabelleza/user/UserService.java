package pe.respirabelleza.user;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.Roles;
import pe.respirabelleza.security.AuthUser;

/**
 * Gestión de usuarios respetando la jerarquía: Gerente y Administrador tienen
 * {@code users:manage}, y además cada actor solo crea / edita / quita a
 * usuarios de nivel inferior al suyo.
 */
@Service
public class UserService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final DomainEvents events;
    private final pe.respirabelleza.notification.NotificationService notifier;

    public UserService(UserRepository users, PasswordEncoder encoder, DomainEvents events,
                       pe.respirabelleza.notification.NotificationService notifier) {
        this.notifier = notifier;
        this.users = users;
        this.encoder = encoder;
        this.events = events;
    }

    public List<Map<String, Object>> list(String role, String q) { return users.list(role, q); }

    public List<Map<String, Object>> doctors() { return users.activeByRole("medico"); }

    /** Roles que el actor puede asignar (gerente: todos; administrador: todos menos gerente). */
    public List<Map<String, Object>> assignableRoles(AuthUser actor) {
        return users.roles().stream().filter(r -> Roles.canManage(actor.role(), Rows.str(r, "code"))).toList();
    }

    private Map<String, Object> manageable(AuthUser actor, long id) {
        Map<String, Object> target = users.findPublicById(id);
        if (target == null) throw AppException.notFound("Usuario no encontrado");
        if (id == actor.id()) throw AppException.forbidden("No puedes modificar tu propia cuenta desde aquí");
        if (!Roles.canManage(actor.role(), Rows.str(target, "role"))) {
            throw AppException.forbidden("Solo un gerente puede modificar a otro gerente");
        }
        return target;
    }

    /**
     * Validación de perfiles duplicados: si el dato ya pertenece a otra cuenta se informa
     * con un mensaje claro (qué dato y a quién pertenece) en lugar de un error genérico.
     */
    private void assertNotDuplicated(String username, String email, String dni, Long exceptId) {
        Map<String, Object> dup;
        if (username != null && (dup = users.findDuplicate("username", username, exceptId)) != null) {
            throw new AppException(409, "DUPLICATE_USERNAME", "Ya existe un perfil con el usuario «" + username + "» ("
                    + Rows.str(dup, "full_name") + "). Elige otro nombre de usuario.", Map.of("field", "username"));
        }
        if (email != null && (dup = users.findDuplicate("email", email, exceptId)) != null) {
            throw new AppException(409, "DUPLICATE_EMAIL", "El correo " + email + " ya está registrado para "
                    + Rows.str(dup, "full_name") + " (@" + Rows.str(dup, "username") + ").", Map.of("field", "email"));
        }
        if (dni != null && (dup = users.findDuplicate("dni", dni, exceptId)) != null) {
            throw new AppException(409, "DUPLICATE_DNI", "El DNI " + dni + " ya pertenece a "
                    + Rows.str(dup, "full_name") + " (@" + Rows.str(dup, "username") + ")"
                    + (Rows.bool(dup, "active") ? "." : ", que está desactivado. Reactívalo en lugar de crear otro perfil."),
                    Map.of("field", "dni"));
        }
    }

    private static String dni(Body b) {
        String d = b.str("dni");
        if (d == null || d.isBlank()) return null;
        if (!d.matches("^\\d{8}$")) throw new AppException(400, "VALIDATION", "El DNI debe tener 8 dígitos", Map.of("field", "dni"));
        return d;
    }

    /** No se puede dejar la clínica sin un gerente activo. */
    private void assertKeepsManager(Map<String, Object> target, String newRole, Boolean newActive) {
        boolean isActiveManager = "gerente".equals(Rows.str(target, "role")) && Rows.bool(target, "active");
        boolean losesManager = (newRole != null && !"gerente".equals(newRole)) || Boolean.FALSE.equals(newActive);
        if (isActiveManager && losesManager && users.activeManagers() <= 1) {
            throw AppException.conflict("Debe quedar al menos un gerente activo en la clínica");
        }
    }

    @org.springframework.transaction.annotation.Transactional   // todo o nada: no quedan perfiles a medio crear
    public Map<String, Object> create(Body b, AuthUser actor) {
        b.require("username", "email", "full_name", "role", "password");
        String role = b.str("role");
        if (Roles.Role.of(role) == null) throw AppException.badRequest("Rol no válido");
        if (!Roles.canManage(actor.role(), role)) throw AppException.forbidden("No puedes crear usuarios con ese rol");
        String username = b.str("username");
        String email = b.str("email").toLowerCase();
        if (!Body.USERNAME.matcher(username).matches()) throw AppException.badRequest("Usuario: 3-30 caracteres (letras, números, . _ -)");
        if (!Body.EMAIL.matcher(email).matches()) throw AppException.badRequest("Correo electrónico no válido");
        Body.assertStrongPassword(b.raw("password"));
        String dni = dni(b);
        assertNotDuplicated(username, email, dni, null);

        double shift = b.num("shift_hours") == null ? 8 : b.num("shift_hours");
        long id = users.insert(username, email, b.str("full_name", 120), role, shift,
                encoder.encode(b.raw("password")), true /* clave temporal */, actor.id());
        Map<String, Object> extra = new HashMap<>();
        if (dni != null) extra.put("dni", dni);
        String specialty = b.str("specialty", 80);
        if (specialty != null && "medico".equals(role)) extra.put("specialty", specialty);
        if (!extra.isEmpty()) users.update(id, extra);
        events.publish("user.created", actor.id(), "AHOMcuenta", id, Map.of("role", role));
        Map<String, Object> created = users.findPublicById(id);
        notifier.welcomeStaff(created);                         // aviso de bienvenida (correo / interno)
        return created;
    }

    public Map<String, Object> update(long id, Body b, AuthUser actor) {
        Map<String, Object> target = manageable(actor, id);
        Map<String, Object> ch = new HashMap<>();
        if (b.present("dni")) {
            String d = dni(b);
            assertNotDuplicated(null, null, d, id);
            ch.put("dni", d);
        }
        if (b.has("full_name")) ch.put("full_name", b.str("full_name", 120));
        if (b.has("email")) {
            String email = b.str("email").toLowerCase();
            if (!Body.EMAIL.matcher(email).matches()) throw AppException.badRequest("Correo electrónico no válido");
            assertNotDuplicated(null, email, null, id);
            ch.put("email", email);
        }
        if (b.has("shift_hours")) {
            double s = b.num("shift_hours");
            if (s <= 0 || s > 24) throw AppException.badRequest("Jornada inválida (1 a 24 horas)");
            ch.put("shift_hours", s);
        }
        if (b.present("specialty")) ch.put("specialty", b.str("specialty", 80));   // se muestra en la página web
        if (b.has("role")) {
            String newRole = b.str("role");
            if (Roles.Role.of(newRole) == null) throw AppException.badRequest("Rol no válido");
            if (!Roles.canManage(actor.role(), newRole)) throw AppException.forbidden("Solo un gerente puede asignar el rol de gerente");
            assertKeepsManager(target, newRole, null);
            ch.put("role", newRole);
        }
        if (b.present("active")) {
            boolean active = Boolean.TRUE.equals(b.bool("active"));
            assertKeepsManager(target, null, active);
            ch.put("active", active);
        }
        if (Boolean.TRUE.equals(b.bool("unlock"))) {
            ch.put("failed_attempts", 0);
            ch.put("locked_at", null);
        }
        boolean passwordReset = b.has("password");
        if (passwordReset) {
            Body.assertStrongPassword(b.raw("password"));
            ch.put("password_hash", encoder.encode(b.raw("password")));
            ch.put("must_change_password", true);
        }
        users.update(id, ch);
        Map<String, Object> details = new HashMap<>(ch);
        details.remove("password_hash");
        details.put("passwordReset", passwordReset);
        events.publish("user.updated", actor.id(), "AHOMcuenta", id, details);
        return users.findPublicById(id);
    }

    /**
     * "Quitar" usuario = baja lógica. Se conservan su asistencia, citas y
     * registros clínicos por trazabilidad legal.
     */
    public void deactivate(long id, AuthUser actor) {
        assertKeepsManager(manageable(actor, id), null, false);
        users.update(id, Map.of("active", false));
        events.publish("user.deactivated", actor.id(), "AHOMcuenta", id);
    }
}
