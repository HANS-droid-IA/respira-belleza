package pe.respirabelleza.report;

import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reportes (gerencia/administración). Añada {@code ?format=csv} para descargar en CSV. */
@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAuthority('reports:view')")
public class ReportController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ReportService service;

    public ReportController(ReportService service) { this.service = service; }

    @GetMapping("/sales")
    public ResponseEntity<?> sales(@RequestParam(defaultValue = "DIA") String group, @RequestParam(required = false) String from,
                                   @RequestParam(required = false) String to, @RequestParam(defaultValue = "json") String format) {
        return respond(service.ventasPorPeriodo(group, from, to), format, "ventas");
    }

    @GetMapping("/sales/by-seller")
    public ResponseEntity<?> bySeller(@RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                      @RequestParam(defaultValue = "json") String format) {
        return respond(service.ventasPorVendedor(from, to), format, "ventas-por-vendedor");
    }

    @GetMapping("/products/top")
    public ResponseEntity<?> top(@RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                 @RequestParam(defaultValue = "10") int limit, @RequestParam(defaultValue = "json") String format) {
        return respond(service.productosMasVendidos(from, to, limit), format, "productos-mas-vendidos");
    }

    @GetMapping("/appointments")
    public ResponseEntity<?> appointments(@RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                          @RequestParam(defaultValue = "json") String format) {
        return respond(service.citasPorEstado(from, to), format, "citas-por-estado");
    }

    @GetMapping("/services")
    public ResponseEntity<?> services(@RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                      @RequestParam(defaultValue = "json") String format) {
        return respond(service.servicios(from, to), format, "servicios");
    }

    @GetMapping("/inventory")
    public ResponseEntity<?> inventory(@RequestParam(defaultValue = "0") String low, @RequestParam(defaultValue = "json") String format) {
        return respond(service.inventario("1".equals(low)), format, "inventario");
    }

    private static ResponseEntity<?> respond(Reporte r, String format, String name) {
        if (!"csv".equalsIgnoreCase(format)) return ResponseEntity.ok(r);
        return ResponseEntity.ok()
            .contentType(CSV)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(name + "_" + r.from() + "_" + r.to() + ".csv").build().toString())
            .body(r.toCsv());
    }
}
