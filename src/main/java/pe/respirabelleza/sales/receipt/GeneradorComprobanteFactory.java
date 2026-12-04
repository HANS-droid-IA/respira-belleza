package pe.respirabelleza.sales.receipt;

import org.springframework.stereotype.Component;

/**
 * PATRÓN FACTORY METHOD (parametrizado) — portado de EstéticaPlus.
 *
 * <p><b>Problema:</b> el comprobante se entrega en distintos formatos (texto para
 * impresoras térmicas, HTML para pantalla o correo). Si el servicio hiciera {@code new}
 * de cada clase quedaría acoplado a todas las implementaciones.
 *
 * <p><b>Solución:</b> {@link #crear(FormatoComprobante)} decide qué clase concreta instanciar
 * y devuelve la interfaz. Agregar un formato (p. ej. PDF) es una clase nueva y un caso más aquí.
 */
@Component
public class GeneradorComprobanteFactory {

    public GeneradorComprobante crear(FormatoComprobante formato) {
        return switch (formato) {
            case TEXTO -> new GeneradorComprobanteTexto();
            case HTML -> new GeneradorComprobanteHtml();
        };
    }
}
