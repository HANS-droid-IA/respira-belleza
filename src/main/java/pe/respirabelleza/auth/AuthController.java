package pe.respirabelleza.auth;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.common.Body;
import pe.respirabelleza.security.AuthUser;

/**
 * Endpoints de acceso. Los controladores son delgados: traducen HTTP ⇄
 * servicio y no contienen reglas de negocio ni SQL.
 */
@RestController
@RequestMapping("/api")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) { this.auth = auth; }

    /* ─────────── Públicos ─────────── */

    @PostMapping("/auth/login")
    public Map<String, Object> login(@RequestBody Map<String, Object> body) {
        Body b = Body.of(body);
        return auth.login(b.str("username"), b.raw("password"));
    }

    @PostMapping("/auth/recover")
    public Map<String, Object> recover(@RequestBody Map<String, Object> body) {
        Body b = Body.of(body);
        return Map.of("message", auth.startRecovery(b.str("method"), b.str("identifier"), b.str("reason", 300)));
    }

    @PostMapping("/auth/reset")
    public Map<String, Object> reset(@RequestBody Map<String, Object> body) {
        Body b = Body.of(body);
        auth.resetWithToken(b.str("token"), b.raw("newPassword"));
        return Map.of("message", "Contraseña restablecida. Ya puedes iniciar sesión.");
    }

    /** Nueva contraseña con el código de 6 dígitos enviado al correo (también desbloquea la cuenta). */
    @PostMapping("/auth/reset-code")
    public Map<String, Object> resetWithCode(@RequestBody Map<String, Object> body) {
        Body b = Body.of(body);
        auth.resetWithCode(b.str("identifier"), b.str("code"), b.raw("newPassword"));
        return Map.of("message", "Listo: tu contraseña se cambió y tu cuenta está desbloqueada. Ya puedes iniciar sesión.");
    }

    /* ─────────── Con sesión ─────────── */

    @GetMapping("/auth/me")
    public Map<String, Object> me(@AuthenticationPrincipal AuthUser me) {
        return auth.profile(me.id());
    }

    @PostMapping("/auth/change-password")
    public Map<String, Object> changePassword(@AuthenticationPrincipal AuthUser me, @RequestBody Map<String, Object> body) {
        Body b = Body.of(body);
        auth.changePassword(me, b.raw("currentPassword"), b.raw("newPassword"));
        return Map.of("message", "Contraseña actualizada correctamente");
    }

    /* ─────────── Solicitudes de recuperación (solo Gerente) ─────────── */

    @GetMapping("/recovery-requests")
    @PreAuthorize("hasAuthority('recovery:approve')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String status) {
        return auth.listRecoveryRequests(status);
    }

    @PostMapping("/recovery-requests/{id}/approve")
    @PreAuthorize("hasAuthority('recovery:approve')")
    public Map<String, Object> approve(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        return auth.approveRecovery(id, me);
    }

    @PostMapping("/recovery-requests/{id}/reject")
    @PreAuthorize("hasAuthority('recovery:approve')")
    public ResponseEntity<Void> reject(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        auth.rejectRecovery(id, me);
        return ResponseEntity.noContent().build();
    }
}
