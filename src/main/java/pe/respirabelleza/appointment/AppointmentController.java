package pe.respirabelleza.appointment;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.common.Body;
import pe.respirabelleza.security.AuthUser;

/** Endpoints de la agenda (vista tipo calendario en el frontend). */
@RestController
@RequestMapping("/api/appointments")
public class AppointmentController {

    private final AppointmentService service;

    public AppointmentController(AppointmentService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("hasAuthority('appointments:view')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String from,
                                          @RequestParam(required = false) String to,
                                          @RequestParam(required = false) Long doctorId,
                                          @RequestParam(required = false) String status,
                                          @AuthenticationPrincipal AuthUser me) {
        return service.list(from, to, doctorId, status, me);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('appointments:manage')")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(Body.of(body), me));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('appointments:manage')")
    public Map<String, Object> reschedule(@PathVariable long id, @RequestBody Map<String, Object> body,
                                          @AuthenticationPrincipal AuthUser me) {
        return service.reschedule(id, Body.of(body), me);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('appointments:status', 'appointments:manage')")
    public Map<String, Object> status(@PathVariable long id, @RequestBody Map<String, Object> body,
                                      @AuthenticationPrincipal AuthUser me) {
        return service.setStatus(id, Body.of(body).str("status"), me);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('appointments:manage')")
    public ResponseEntity<Void> remove(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        service.remove(id, me);
        return ResponseEntity.noContent().build();
    }
}
