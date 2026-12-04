package pe.respirabelleza.security;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.Roles;

/**
 * Usuario autenticado de la petición en curso (el "principal" de Spring
 * Security). Se inyecta en los controladores con {@code @AuthenticationPrincipal}.
 *
 * @param id                 id del usuario
 * @param username           nombre de usuario
 * @param role               código de rol ('gerente', 'medico', ...)
 * @param mustChangePassword true si usa una contraseña temporal
 * @param permissions        permisos del rol
 */
public record AuthUser(long id, String username, String role, boolean mustChangePassword, Set<String> permissions) {

    public static AuthUser from(Map<String, Object> row) {
        String role = Rows.str(row, "role");
        Roles.Role r = Roles.Role.of(role);
        return new AuthUser(Rows.id(row, "id"), Rows.str(row, "username"), role,
                Rows.bool(row, "must_change_password"), r == null ? Set.of() : r.permissions());
    }

    public boolean can(Roles.Permission p) { return permissions.contains(p.code); }

    public boolean isDoctor() { return "medico".equals(role); }

    public Collection<? extends GrantedAuthority> authorities() {
        return permissions.stream().map(SimpleGrantedAuthority::new).toList();
    }
}
