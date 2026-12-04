package pe.respirabelleza.user;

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

/** Usuarios (Gerente / Administrador) y lista de médicos para la agenda. */
@RestController
@RequestMapping("/api")
public class UserController {

    private final UserService service;

    public UserController(UserService service) { this.service = service; }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('users:manage')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String role,
                                          @RequestParam(required = false) String q) {
        return service.list(role, q);
    }

    @GetMapping("/users/roles")
    @PreAuthorize("hasAuthority('users:manage')")
    public List<Map<String, Object>> roles(@AuthenticationPrincipal AuthUser me) {
        return service.assignableRoles(me);
    }

    @PostMapping("/users")
    @PreAuthorize("hasAuthority('users:manage')")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(Body.of(body), me));
    }

    @PatchMapping("/users/{id}")
    @PreAuthorize("hasAuthority('users:manage')")
    public Map<String, Object> update(@PathVariable long id, @RequestBody Map<String, Object> body,
                                      @AuthenticationPrincipal AuthUser me) {
        return service.update(id, Body.of(body), me);
    }

    @DeleteMapping("/users/{id}")
    @PreAuthorize("hasAuthority('users:manage')")
    public ResponseEntity<Void> remove(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        service.deactivate(id, me);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/doctors")
    @PreAuthorize("hasAuthority('appointments:view')")
    public List<Map<String, Object>> doctors() {
        return service.doctors();
    }
}
