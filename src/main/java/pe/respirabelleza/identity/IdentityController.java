package pe.respirabelleza.identity;

import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;

/** Autocompletar nombre por DNI al registrar pacientes/clientes. */
@RestController
public class IdentityController {

    private final IdentityService service;

    public IdentityController(IdentityService service) { this.service = service; }

    /** DNI aleatorio libre + datos ficticios (proveedor de pruebas). */
    @GetMapping("/api/identity/dni-aleatorio")
    @PreAuthorize("hasAuthority('identity:lookup') or hasAuthority('users:manage')")
    public Map<String, Object> random(HttpServletRequest req) { return service.randomDni(req.getRemoteAddr()); }

    /* ── Página web pública (registro de pacientes) ── */

    @GetMapping("/api/public/dni-info")
    public Map<String, Object> publicInfo() {
        Map<String, Object> i = service.info();
        return Map.of("lookup", i.get("public_lookup"), "random", (Boolean) i.get("random") && service.publicAllowed());
    }

    @GetMapping("/api/public/dni/{dni}")
    public Map<String, Object> publicLookup(@PathVariable String dni, HttpServletRequest req) {
        guardPublic();
        Map<String, Object> r = service.publicLookup(dni, req.getRemoteAddr());
        return Map.of("dni", r.get("dni"), "full_name", r.get("full_name"), "source", r.get("source"),
                "test_provider", r.get("test_provider"));          // solo lo mínimo: el nombre
    }

    @GetMapping("/api/public/dni-aleatorio")
    public Map<String, Object> publicRandom(HttpServletRequest req) {
        guardPublic();
        Map<String, Object> r = service.randomDni(req.getRemoteAddr());
        return Map.of("dni", r.get("dni"), "full_name", r.get("full_name"), "source", r.get("source"), "random", true);
    }

    private void guardPublic() {
        if (!service.publicAllowed()) {
            throw new pe.respirabelleza.common.AppException(403, "DNI_LOOKUP_DISABLED",
                    "El autocompletado por DNI no está disponible en la web. Escribe tu nombre completo.");
        }
    }

    @GetMapping("/api/identity/info")
    @PreAuthorize("hasAuthority('identity:lookup') or hasAuthority('users:manage')")
    public Map<String, Object> info() { return service.info(); }

    @GetMapping("/api/identity/dni/{dni}")
    @PreAuthorize("hasAuthority('identity:lookup') or hasAuthority('users:manage')")
    public Map<String, Object> lookup(@PathVariable String dni, HttpServletRequest req) {
        return service.lookup(dni, req.getRemoteAddr());
    }
}
