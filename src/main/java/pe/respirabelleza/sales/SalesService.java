package pe.respirabelleza.sales;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.ComercialProperties;
import pe.respirabelleza.config.Roles.Permission;
import pe.respirabelleza.sales.receipt.ComprobanteDirector;
import pe.respirabelleza.sales.receipt.FormatoComprobante;
import pe.respirabelleza.sales.receipt.GeneradorComprobante;
import pe.respirabelleza.sales.receipt.GeneradorComprobanteFactory;
import pe.respirabelleza.security.AuthUser;

/**
 * Consultas y ciclo de vida de las ventas: registrada → verificada | anulada.
 * (El registro en sí pasa por la cadena de decoradores → {@link VentaFacade}).
 */
@Service
public class SalesService {

    /** Comprobante ya generado, listo para enviarse al navegador. */
    public record ComprobanteGenerado(String contenido, org.springframework.http.MediaType tipo, String nombreArchivo) { }

    private final SalesRepository repo;
    private final ComprobanteDirector director;
    private final GeneradorComprobanteFactory generadores;
    private final ComercialProperties comercial;
    private final DomainEvents events;

    public SalesService(SalesRepository repo, ComprobanteDirector director, GeneradorComprobanteFactory generadores,
                        ComercialProperties comercial, DomainEvents events) {
        this.repo = repo;
        this.director = director;
        this.generadores = generadores;
        this.comercial = comercial;
        this.events = events;
    }

    public List<Map<String, Object>> sellableProducts(String q) { return repo.sellableProducts(q); }

    /** Un vendedor solo ve sus ventas; quien tiene sales:manage ve todas. */
    public List<Map<String, Object>> list(AuthUser me, String from, String to, String status, Long sellerId, String q) {
        Long seller = me.can(Permission.SALES_MANAGE) ? sellerId : Long.valueOf(me.id());
        String st = status == null || status.isBlank() ? null : status;
        if (st != null && !List.of("registrada", "verificada", "anulada").contains(st)) {
            throw AppException.badRequest("Estado inválido");
        }
        return repo.search(date(from), date(to), st, seller, q);
    }

    public Map<String, Object> get(long id, AuthUser me) { return withAccess(id, me); }

    @Transactional
    public Map<String, Object> verify(long id, AuthUser me) {
        Map<String, Object> v = repo.lockSale(id);
        if (v == null) throw AppException.notFound("Venta no encontrada");
        if (!"registrada".equals(Rows.str(v, "status"))) {
            throw AppException.conflict("Solo se verifican ventas en estado registrada (actual: " + Rows.str(v, "status") + ")");
        }
        repo.markVerified(id, me.id());
        events.publish("sale.verified", me.id(), "AHOMventa", id, Map.of("code", Rows.str(v, "code")));
        return repo.findFull(id);
    }

    /** Anula y reingresa el stock de cada línea al kardex (todo en una transacción). */
    @Transactional
    public Map<String, Object> voidSale(long id, String reason, AuthUser me) {
        if (reason == null || reason.isBlank() || reason.trim().length() < 5) {
            throw AppException.badRequest("Indique el motivo de la anulación (mínimo 5 caracteres)", "VALIDATION");
        }
        String motivo = reason.trim().length() > 255 ? reason.trim().substring(0, 255) : reason.trim();
        Map<String, Object> v = repo.lockSale(id);
        if (v == null) throw AppException.notFound("Venta no encontrada");
        if ("anulada".equals(Rows.str(v, "status"))) throw AppException.conflict("La venta ya está anulada");
        OffsetDateTime soldAt = OffsetDateTime.parse(Rows.str(v, "sold_at"));
        if (soldAt.isBefore(OffsetDateTime.now().minusDays(comercial.diasMaximosAnulacion()))) {
            throw AppException.badRequest("Solo se anulan ventas con hasta " + comercial.diasMaximosAnulacion() + " días de antigüedad");
        }
        String code = Rows.str(v, "code");
        List<Map<String, Object>> lineas = new java.util.ArrayList<>(repo.details(id));
        lineas.sort(java.util.Comparator.comparingLong(d -> Rows.id(d, "product_id")));   // mismo orden de bloqueo que la venta
        for (Map<String, Object> d : lineas) {
            long pid = Rows.id(d, "product_id");
            Map<String, Object> p = repo.lockProduct(pid);
            double nuevo = Rows.dbl(p, "stock") + Rows.dbl(d, "quantity");
            repo.setStock(pid, nuevo);
            repo.insertMovement(pid, me.id(), "entrada", Rows.dbl(d, "quantity"), nuevo, "Anulación " + code, id);
        }
        repo.markVoided(id, me.id(), motivo);
        events.publish("sale.voided", me.id(), "AHOMventa", id, Map.of("code", code, "reason", motivo));
        return repo.findFull(id);
    }

    /** Builder (estructura) + Factory Method (formato). */
    public ComprobanteGenerado receipt(long id, FormatoComprobante formato, AuthUser me) {
        Map<String, Object> v = withAccess(id, me);
        GeneradorComprobante generador = generadores.crear(formato);            // Factory Method
        String contenido = generador.generar(director.construir(v));            // Builder
        return new ComprobanteGenerado(contenido, generador.tipoContenido(), Rows.str(v, "code") + "." + generador.extension());
    }

    public Map<String, Object> stats(AuthUser me) {
        return repo.stats(me.can(Permission.SALES_MANAGE) ? null : me.id());
    }

    private Map<String, Object> withAccess(long id, AuthUser me) {
        Map<String, Object> v = repo.findFull(id);
        if (v == null) throw AppException.notFound("Venta no encontrada");
        if (!me.can(Permission.SALES_MANAGE) && Rows.id(v, "seller_id") != me.id()) {
            throw AppException.forbidden("Solo puede consultar sus propias ventas");
        }
        return v;
    }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Fecha inválida: " + s, "VALIDATION");
        }
    }
}
