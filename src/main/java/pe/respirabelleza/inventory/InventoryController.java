package pe.respirabelleza.inventory;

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
import pe.respirabelleza.security.AuthUser;

/** Almacén de productos. */
@RestController
@RequestMapping("/api/products")
public class InventoryController {

    private final InventoryService service;

    public InventoryController(InventoryService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("hasAuthority('inventory:view')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String q,
                                          @RequestParam(required = false) String low) {
        return service.list(q, "1".equals(low));
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('inventory:view')")
    public Map<String, Object> stats() { return service.stats(); }

    @GetMapping("/movements")
    @PreAuthorize("hasAuthority('inventory:view')")
    public List<Map<String, Object>> movements(@RequestParam(required = false) Long productId) {
        return service.movements(productId);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('inventory:manage')")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(Body.of(body), me));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('inventory:manage')")
    public Map<String, Object> update(@PathVariable long id, @RequestBody Map<String, Object> body,
                                      @AuthenticationPrincipal AuthUser me) {
        return service.update(id, Body.of(body), me);
    }

    @PostMapping("/{id}/movements")
    @PreAuthorize("hasAnyAuthority('inventory:consume', 'inventory:manage')")
    public Map<String, Object> move(@PathVariable long id, @RequestBody Map<String, Object> body,
                                    @AuthenticationPrincipal AuthUser me) {
        return service.move(id, Body.of(body), me);
    }
}
