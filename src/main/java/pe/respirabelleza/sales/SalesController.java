package pe.respirabelleza.sales;

import java.util.List;
import java.util.Map;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.sales.receipt.FormatoComprobante;
import pe.respirabelleza.security.AuthUser;

/** Punto de venta y gestión de ventas (módulo EstéticaPlus). */
@RestController
@RequestMapping("/api/sales")
public class SalesController {

    private final RegistroVentaService registro;   // cadena de decoradores
    private final SalesService service;

    public SalesController(RegistroVentaService registro, SalesService service) {
        this.registro = registro;
        this.service = service;
    }

    @GetMapping("/products")
    @PreAuthorize("hasAnyAuthority('sales:create', 'sales:manage')")
    public List<Map<String, Object>> products(@RequestParam(required = false) String q) {
        return service.sellableProducts(q);
    }

    /** Registra una venta. Los precios se leen de la BD; el total se calcula en el servidor. */
    @PostMapping
    @PreAuthorize("hasAuthority('sales:create')")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(registro.registrar(VentaRequest.from(body), me));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('sales:create', 'sales:manage')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) Long sellerId,
                                          @RequestParam(required = false) String q, @AuthenticationPrincipal AuthUser me) {
        return service.list(me, from, to, status, sellerId, q);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyAuthority('sales:create', 'sales:manage')")
    public Map<String, Object> stats(@AuthenticationPrincipal AuthUser me) { return service.stats(me); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('sales:create', 'sales:manage')")
    public Map<String, Object> get(@PathVariable long id, @AuthenticationPrincipal AuthUser me) { return service.get(id, me); }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasAuthority('sales:manage')")
    public Map<String, Object> verify(@PathVariable long id, @AuthenticationPrincipal AuthUser me) { return service.verify(id, me); }

    @PostMapping("/{id}/void")
    @PreAuthorize("hasAuthority('sales:manage')")
    public Map<String, Object> voidSale(@PathVariable long id, @RequestBody Map<String, Object> body,
                                        @AuthenticationPrincipal AuthUser me) {
        return service.voidSale(id, Body.of(body).str("reason"), me);
    }

    /** Comprobante interno en TEXTO o HTML (Builder + Factory Method). */
    @GetMapping("/{id}/receipt")
    @PreAuthorize("hasAnyAuthority('sales:create', 'sales:manage')")
    public ResponseEntity<String> receipt(@PathVariable long id, @RequestParam(defaultValue = "TEXTO") String format,
                                          @AuthenticationPrincipal AuthUser me) {
        FormatoComprobante f;
        try {
            f = FormatoComprobante.valueOf(format.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw AppException.badRequest("Formato inválido: use TEXTO o HTML");
        }
        SalesService.ComprobanteGenerado c = service.receipt(id, f, me);
        return ResponseEntity.ok()
            .contentType(c.tipo())
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(c.nombreArchivo()).build().toString())
            .body(c.contenido());
    }
}
