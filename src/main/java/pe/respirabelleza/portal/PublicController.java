package pe.respirabelleza.portal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.config.ComercialProperties;

/**
 * API de la página web pública (sin inicio de sesión, solo lectura).
 * Muestra la MISMA información que la intranet (tratamientos, productos y precios de
 * PostgreSQL) para que web y base de datos siempre coincidan.
 */
@RestController
@RequestMapping("/api/public")
public class PublicController {

    private final PortalRepository repo;
    private final ComercialProperties clinica;
    private final PoliticaReserva politica;

    public PublicController(PortalRepository repo, ComercialProperties clinica, PoliticaReserva politica) {
        this.repo = repo;
        this.clinica = clinica;
        this.politica = politica;
    }

    @GetMapping("/info")
    public ResponseEntity<Map<String, Object>> info() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", clinica.nombreEmpresa());
        out.put("address", clinica.direccion());
        out.put("phone", blankToNull(clinica.telefono()));
        out.put("email", blankToNull(clinica.correo()));
        out.put("hours", clinica.horario());
        out.put("policy", politica.descripcion());
        out.put("stats", repo.stats());
        return cached(out);
    }

    @GetMapping("/treatments")
    public ResponseEntity<List<Map<String, Object>>> treatments() { return cached(repo.treatments()); }

    @GetMapping("/products")
    public ResponseEntity<List<Map<String, Object>>> products(@RequestParam(required = false) String q,
                                                              @RequestParam(required = false) String category) {
        return cached(repo.products(q, category));
    }

    @GetMapping("/product-categories")
    public ResponseEntity<List<String>> categories() { return cached(repo.productCategories()); }

    @GetMapping("/team")
    public ResponseEntity<List<Map<String, Object>>> team() {
        List<Map<String, Object>> doctors = repo.doctors();
        doctors.forEach(d -> d.remove("id"));                     // la web pública no necesita ids internos
        return cached(doctors);
    }

    private static <T> ResponseEntity<T> cached(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofSeconds(60)).cachePublic()).body(body);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
