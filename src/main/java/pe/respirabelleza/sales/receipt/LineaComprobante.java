package pe.respirabelleza.sales.receipt;

import java.math.BigDecimal;

/** Línea inmutable de un comprobante. */
public record LineaComprobante(String descripcion, int cantidad, BigDecimal precioUnitario, BigDecimal subtotal) { }
