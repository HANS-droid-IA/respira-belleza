package pe.respirabelleza.treatment;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.common.Body;
import pe.respirabelleza.config.Roles.Permission;
import pe.respirabelleza.security.AuthUser;

/** Catálogo de tratamientos / servicios. */
@RestController
@RequestMapping("/api/treatments")
public class TreatmentController {

    private final TreatmentService service;

    public TreatmentController(TreatmentService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('treatments:view', 'appointments:view')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String all, @AuthenticationPrincipal AuthUser me) {
        return service.list("1".equals(all) && me.can(Permission.TREATMENTS_MANAGE));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('treatments:manage')")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(Body.of(body), me));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('treatments:manage')")
    public Map<String, Object> update(@PathVariable long id, @RequestBody Map<String, Object> body,
                                      @AuthenticationPrincipal AuthUser me) {
        return service.update(id, Body.of(body), me);
    }
}
