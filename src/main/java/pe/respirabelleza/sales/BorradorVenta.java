package pe.respirabelleza.sales;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.ComercialProperties;

/**
 * PATRÓN PROTOTYPE (alcance "prototype" de Spring) — portado de EstéticaPlus.
 *
 * <p><b>Problema:</b> la fachada de ventas es un singleton compartido por todos los
 * vendedores; si guardara en sus campos las líneas de la venta en curso, dos ventas
 * simultáneas se mezclarían.
 *
 * <p><b>Solución:</b> cada vez que la fachada pide un borrador ({@code ObjectProvider.getObject()})
 * Spring entrega una instancia NUEVA, ya configurada con la política comercial. El borrador
 * calcula subtotales, descuento, impuesto y total usando SOLO precios leídos de PostgreSQL.
 */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class BorradorVenta {

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    /** Línea calculada del borrador. */
    public record Linea(long productId, String nombre, double stockAntes, int cantidad,
                        BigDecimal precioUnitario, BigDecimal subtotal) { }

    private final ComercialProperties comercial;
    private final List<Linea> lineas = new ArrayList<>();

    public BorradorVenta(ComercialProperties comercial) { this.comercial = comercial; }

    /** Subtotal de la línea = precio de venta vigente × cantidad. */
    public void agregar(Map<String, Object> producto, int cantidad) {
        BigDecimal precio = BigDecimal.valueOf(Rows.dbl(producto, "sale_price")).setScale(2, RoundingMode.HALF_UP);
        BigDecimal subtotal = precio.multiply(BigDecimal.valueOf(cantidad)).setScale(2, RoundingMode.HALF_UP);
        lineas.add(new Linea(Rows.id(producto, "id"), Rows.str(producto, "name"), Rows.dbl(producto, "stock"),
                cantidad, precio, subtotal));
    }

    public List<Linea> getLineas() { return Collections.unmodifiableList(lineas); }

    public boolean estaVacio() { return lineas.isEmpty(); }

    public BigDecimal subtotal() {
        return lineas.stream().map(Linea::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    }

    /** Descuento general (comercial.descuento-porcentaje). */
    public BigDecimal descuento() { return porcentaje(subtotal(), comercial.descuentoPorcentaje()); }

    /** Impuesto sobre la base con descuento (comercial.igv-porcentaje). */
    public BigDecimal impuesto() { return porcentaje(subtotal().subtract(descuento()), comercial.igvPorcentaje()); }

    public BigDecimal total() {
        return subtotal().subtract(descuento()).add(impuesto()).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal porcentaje(BigDecimal base, BigDecimal pct) {
        if (pct == null || pct.signum() <= 0) return BigDecimal.ZERO.setScale(2);
        return base.multiply(pct).divide(CIEN, 2, RoundingMode.HALF_UP);
    }
}
