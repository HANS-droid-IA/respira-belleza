package pe.respirabelleza.config;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Parámetros comerciales (prefijo {@code comercial.}), heredados de EstéticaPlus.
 *
 * <p>Patrón <b>Configuration Object</b>: los porcentajes y reglas de negocio
 * de ventas se cambian en {@code application.yml} sin tocar código.
 *
 * @param nombreEmpresa         razón comercial que se imprime en el comprobante
 * @param ruc                   RUC mostrado en el comprobante (opcional)
 * @param igvPorcentaje         impuesto que se suma al subtotal (0 = precios con IGV incluido)
 * @param descuentoPorcentaje   descuento general aplicado a cada venta (0 = sin descuento)
 * @param diasMaximosAnulacion  antigüedad máxima de una venta para poder anularla
 * @param direccion             dirección mostrada en la página web
 * @param telefono              teléfono de contacto (vacío = no se muestra)
 * @param correo                correo de contacto (vacío = no se muestra)
 * @param horario               horario de atención mostrado en la web
 */
@ConfigurationProperties(prefix = "comercial")
public record ComercialProperties(
        String nombreEmpresa,
        String ruc,
        BigDecimal igvPorcentaje,
        BigDecimal descuentoPorcentaje,
        int diasMaximosAnulacion,
        String direccion,
        String telefono,
        String correo,
        String horario) {

    public ComercialProperties {
        if (nombreEmpresa == null || nombreEmpresa.isBlank()) nombreEmpresa = "Respira Belleza";
        if (igvPorcentaje == null) igvPorcentaje = BigDecimal.ZERO;
        if (descuentoPorcentaje == null) descuentoPorcentaje = BigDecimal.ZERO;
        if (diasMaximosAnulacion <= 0) diasMaximosAnulacion = 30;
        if (direccion == null || direccion.isBlank()) direccion = "Lima, Perú";
        if (horario == null || horario.isBlank()) horario = "Lunes a sábado · 9:00 a 19:00";
    }
}
