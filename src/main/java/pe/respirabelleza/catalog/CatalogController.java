package pe.respirabelleza.catalog;

import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Árbol del catálogo (Composite). */
@RestController
public class CatalogController {

    private final CatalogService service;

    public CatalogController(CatalogService service) { this.service = service; }

    @GetMapping("/api/catalog")
    @PreAuthorize("hasAuthority('inventory:view')")
    public Map<String, Object> tree() { return service.tree(); }
}
