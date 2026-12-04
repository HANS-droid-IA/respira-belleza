package pe.respirabelleza.notification;

import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.security.AuthUser;

/** Bandeja de notificaciones: intranet (gerencia/administración) y "Mis avisos" del paciente. */
@RestController
public class NotificationController {

    private final NotificationRepository repo;
    private final NotificationService service;
    private final EmailDiagnostico email;

    public NotificationController(NotificationRepository repo, NotificationService service, EmailDiagnostico email) {
        this.repo = repo;
        this.service = service;
        this.email = email;
    }

    /** Verifica el servidor SMTP (Brevo), el usuario/clave y el remitente. */
    @GetMapping("/api/notifications/email/check")
    @PreAuthorize("hasAuthority('audit:view')")
    public Map<String, Object> emailCheck() { return email.verificar(); }

    /** Envía un correo de prueba a la dirección indicada. */
    @PostMapping("/api/notifications/email/test")
    @PreAuthorize("hasAuthority('audit:view')")
    public Map<String, Object> emailTest(@RequestBody Map<String, Object> body) {
        return email.probar(String.valueOf(body.getOrDefault("to", "")));
    }

    @GetMapping("/api/notifications")
    @PreAuthorize("hasAuthority('audit:view')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String status,
                                          @RequestParam(required = false) String channel,
                                          @RequestParam(required = false) String kind) {
        return repo.list(status, channel, kind);
    }

    @GetMapping("/api/notifications/status")
    @PreAuthorize("hasAuthority('audit:view')")
    public Map<String, Object> status() { return service.channelStatus(); }

    @PostMapping("/api/notifications/{id}/retry")
    @PreAuthorize("hasAuthority('audit:view')")
    public Map<String, Object> retry(@PathVariable long id) { return service.retry(id); }

    @GetMapping("/api/portal/notifications")
    @PreAuthorize("hasAuthority('portal:self')")
    public List<Map<String, Object>> mine(@AuthenticationPrincipal AuthUser me) { return repo.byPatient(me.id()); }
}
