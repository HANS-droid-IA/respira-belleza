package pe.respirabelleza.sales.decorator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import pe.respirabelleza.common.Rows;
import pe.respirabelleza.notification.CanalNotificacionFactory;
import pe.respirabelleza.sales.RegistroVentaService;
import pe.respirabelleza.sales.VentaRequest;
import pe.respirabelleza.security.AuthUser;

/**
 * Decorador concreto: tras una venta exitosa avisa al cliente (si tiene correo) con la
 * familia de objetos de la Abstract Factory. Un fallo al notificar nunca revierte la venta.
 */
public class NotificacionVentaDecorator extends RegistroVentaDecorator {

    private static final Logger log = LoggerFactory.getLogger(NotificacionVentaDecorator.class);

    private final CanalNotificacionFactory canal;

    public NotificacionVentaDecorator(RegistroVentaService delegado, CanalNotificacionFactory canal) {
        super(delegado);
        this.canal = canal;
    }

    @Override
    public Map<String, Object> registrar(VentaRequest request, AuthUser vendedor) {
        Map<String, Object> venta = delegado.registrar(request, vendedor);
        String email = Rows.str(venta, "patient_email");
        if (email != null && !email.isBlank()) {
            try {
                Map<String, String> datos = new LinkedHashMap<>();
                datos.put("Cliente", Rows.str(venta, "patient_name"));
                datos.put("Comprobante", Rows.str(venta, "code"));
                datos.put("Productos", String.valueOf(((List<?>) venta.get("items")).size()));
                datos.put("Total", String.format("S/ %.2f", Rows.dbl(venta, "total")));
                canal.notificar(email, "Gracias por su compra - Respira Belleza", datos);
            } catch (RuntimeException e) {
                log.warn("No se pudo notificar la venta {}: {}", Rows.str(venta, "code"), e.getMessage());
            }
        }
        return venta;
    }
}
