package pe.respirabelleza.security;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Json;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.user.UserRepository;

/**
 * Autentica cada petición a la API a partir del encabezado
 * {@code Authorization: Bearer <token>}.
 *
 * <p>Patrón <b>Chain of Responsibility</b>: forma parte de la cadena de filtros
 * de Spring Security. Revalida al usuario contra la base de datos en cada
 * petición: si fue desactivado o bloqueado, su sesión deja de funcionar al
 * instante. Además impide operar con una contraseña temporal sin cambiarla.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Rutas permitidas mientras el usuario tenga una contraseña temporal. */
    private static final Set<String> ALLOWED_WITH_TEMP_PASSWORD = Set.of("/api/auth/me", "/api/auth/change-password");
    /** Rutas públicas: se ignora cualquier token que llegue. */
    private static final Set<String> PUBLIC = Set.of("/api/auth/login", "/api/auth/recover", "/api/auth/reset",
            "/api/portal/login", "/api/portal/register");

    private final JwtService jwt;
    private final UserRepository users;

    public JwtAuthenticationFilter(JwtService jwt, UserRepository users) {
        this.jwt = jwt;
        this.users = users;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String uri = req.getRequestURI();
        return !uri.startsWith("/api/") || PUBLIC.contains(uri) || uri.startsWith("/api/public/")
                || uri.startsWith("/api/files/");                        // enlaces firmados de archivos
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                JwtService.TokenInfo token = jwt.verifyToken(header.substring(7));
                boolean portalRoute = req.getRequestURI().startsWith("/api/portal/");
                if (token.portal() != portalRoute) {
                    // Separación estricta: un paciente nunca entra a la intranet y el personal
                    // no usa el portal con su token de trabajo.
                    throw new AppException(403, "WRONG_AREA", token.portal()
                            ? "Tu cuenta de paciente no tiene acceso a esta sección"
                            : "Inicia sesión como paciente en la página web");
                }
                if (token.portal()) {
                    AuthUser patient = new AuthUser(token.id(), "paciente", "cliente", false, Set.of("portal:self"));
                    SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(patient, null, patient.authorities()));
                    chain.doFilter(req, res);
                    return;
                }
                long id = token.id();
                Map<String, Object> row = users.findPublicById(id);
                if (row == null || !Rows.bool(row, "active") || row.get("locked_at") != null) {
                    throw AppException.unauthorized("Tu cuenta no está disponible", "ACCOUNT_UNAVAILABLE");
                }
                AuthUser user = AuthUser.from(row);
                if (user.mustChangePassword() && !ALLOWED_WITH_TEMP_PASSWORD.contains(req.getRequestURI())) {
                    Json.writeError(res, 403, "MUST_CHANGE_PASSWORD",
                            "Debes cambiar tu contraseña temporal antes de continuar.");
                    return;
                }
                var auth = new UsernamePasswordAuthenticationToken(user, null, user.authorities());
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (AppException e) {
                Json.writeError(res, e.status(), e.code(), e.getMessage());
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
