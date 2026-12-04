package pe.respirabelleza.sales;

import java.util.Map;

import pe.respirabelleza.security.AuthUser;

/**
 * Componente del patrón DECORATOR: interfaz común del servicio base y de sus
 * decoradores (auditoría, notificación). El controlador solo depende de ella.
 */
public interface RegistroVentaService {

    /** @return la venta registrada (con sus líneas) */
    Map<String, Object> registrar(VentaRequest request, AuthUser vendedor);
}
