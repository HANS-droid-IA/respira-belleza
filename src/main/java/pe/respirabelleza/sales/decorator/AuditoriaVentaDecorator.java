package pe.respirabelleza.sales.decorator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.sales.RegistroVentaService;
import pe.respirabelleza.sales.VentaRequest;
import pe.respirabelleza.security.AuthUser;

/** Decorador concreto: registra en "AHOMauditoria" cada venta y cada intento rechazado. */
public class AuditoriaVentaDecorator extends RegistroVentaDecorator {

    private final DomainEvents events;

    public AuditoriaVentaDecorator(RegistroVentaService delegado, DomainEvents events) {
        super(delegado);
        this.events = events;
    }

    @Override
    public Map<String, Object> registrar(VentaRequest request, AuthUser vendedor) {
        try {
            Map<String, Object> venta = delegado.registrar(request, vendedor);
            Map<String, Object> det = new LinkedHashMap<>();
            det.put("code", Rows.str(venta, "code"));
            det.put("items", ((List<?>) venta.get("items")).size());
            det.put("total", Rows.dbl(venta, "total"));
            events.publish("sale.created", vendedor.id(), "AHOMventa", Rows.id(venta, "id"), det);
            return venta;
        } catch (AppException e) {
            events.publish("sale.rejected", vendedor.id(), "AHOMventa", null, Map.of("reason", String.valueOf(e.getMessage())));
            throw e;
        }
    }
}
