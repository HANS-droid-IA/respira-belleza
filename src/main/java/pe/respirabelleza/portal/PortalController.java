package pe.respirabelleza.portal;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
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

/** "Mi cuenta" de la página web: solo tokens de paciente (typ=portal). */
@RestController
@RequestMapping("/api/portal")
public class PortalController {

    private final PortalService service;
    private final PortalRepository repo;

    public PortalController(PortalService service, PortalRepository repo) {
        this.service = service;
        this.repo = repo;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.register(Body.of(body)));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, Object> body) { return service.login(Body.of(body)); }

    @PostMapping("/recover")
    public Map<String, Object> recover(@RequestBody Map<String, Object> body) { return service.requestCode(Body.of(body)); }

    @PostMapping("/reset-code")
    public Map<String, Object> resetCode(@RequestBody Map<String, Object> body) { return service.resetWithCode(Body.of(body)); }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('portal:self')")
    public Map<String, Object> me(@AuthenticationPrincipal AuthUser me) { return service.me(me.id()); }

    @GetMapping("/doctors")
    @PreAuthorize("hasAuthority('portal:self')")
    public List<Map<String, Object>> doctors() { return repo.doctors(); }

    @GetMapping("/slots")
    @PreAuthorize("hasAuthority('portal:self')")
    public Map<String, Object> slots(@RequestParam long treatmentId, @RequestParam long doctorId, @RequestParam String date) {
        return service.slots(treatmentId, doctorId, date);
    }

    @GetMapping("/appointments")
    @PreAuthorize("hasAuthority('portal:self')")
    public List<Map<String, Object>> appointments(@AuthenticationPrincipal AuthUser me) { return service.myAppointments(me.id()); }

    @PostMapping("/appointments")
    @PreAuthorize("hasAuthority('portal:self')")
    public ResponseEntity<Map<String, Object>> book(@RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.book(me.id(), Body.of(body)));
    }

    @PostMapping("/appointments/{id}/cancel")
    @PreAuthorize("hasAuthority('portal:self')")
    public ResponseEntity<Void> cancel(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        service.cancel(me.id(), id);
        return ResponseEntity.noContent().build();
    }
}
