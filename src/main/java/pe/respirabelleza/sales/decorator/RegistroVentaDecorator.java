package pe.respirabelleza.sales.decorator;

import pe.respirabelleza.sales.RegistroVentaService;

/**
 * PATRÓN DECORATOR — decorador abstracto (portado de EstéticaPlus).
 *
 * <p><b>Problema:</b> al registrar una venta se necesitan comportamientos adicionales y
 * opcionales (auditoría, aviso al cliente) que no son lógica de venta. Meterlos en el
 * servicio base lo llenaría de responsabilidades ajenas.
 *
 * <p><b>Solución:</b> cada decorador implementa la misma interfaz, envuelve a otro
 * {@link RegistroVentaService} y añade su comportamiento antes o después de delegar.
 * Se combinan o se quitan en {@link pe.respirabelleza.sales.DecoratorConfig}.
 */
public abstract class RegistroVentaDecorator implements RegistroVentaService {

    protected final RegistroVentaService delegado;

    protected RegistroVentaDecorator(RegistroVentaService delegado) { this.delegado = delegado; }
}
