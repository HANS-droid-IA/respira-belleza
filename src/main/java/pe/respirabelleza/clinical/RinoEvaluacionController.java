package pe.respirabelleza.clinical;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.security.AuthUser;

/** Evaluación para rinoplastia dentro del historial médico del paciente. */
@RestController
@RequestMapping("/api")
public class RinoEvaluacionController {

    private final RinoEvaluacionService service;

    public RinoEvaluacionController(RinoEvaluacionService service) { this.service = service; }

    @GetMapping("/patients/{id}/rino")
    @PreAuthorize("hasAuthority('records:view')")
    public List<Map<String, Object>> list(@PathVariable long id) { return service.list(id); }

    @PostMapping("/patients/{id}/rino")
    @PreAuthorize("hasAuthority('records:create')")
    public ResponseEntity<Map<String, Object>> create(@PathVariable long id, @RequestBody Map<String, Object> body,
                                                      @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(id, body.get("data"), me));
    }

    @GetMapping("/rino/{id}")
    @PreAuthorize("hasAuthority('records:view')")
    public Map<String, Object> get(@PathVariable long id) { return service.get(id); }

    @PutMapping("/rino/{id}")
    @PreAuthorize("hasAuthority('records:create')")
    public Map<String, Object> update(@PathVariable long id, @RequestBody Map<String, Object> body,
                                      @AuthenticationPrincipal AuthUser me) {
        return service.update(id, body.get("data"), me);
    }

    @GetMapping("/rino/formato-word")
    @PreAuthorize("hasAuthority('records:view')")
    public Map<String, Object> template(@AuthenticationPrincipal AuthUser me) { return service.template(me); }
}
