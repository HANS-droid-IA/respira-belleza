package pe.respirabelleza.sales.receipt;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * PATRÓN BUILDER (Builder abstracto) — portado de EstéticaPlus.
 *
 * <p><b>Problema:</b> un comprobante tiene muchos campos (obligatorios y opcionales) y
 * reglas de consistencia (subtotal = suma de líneas; total = subtotal − descuento + impuesto).
 * Un constructor con 16 parámetros sería ilegible y no validaría nada.
 *
 * <p><b>Solución:</b> esta clase define los pasos de construcción (métodos encadenables) y el
 * método final {@link #build()}, que valida lo común y delega en cada builder concreto
 * ({@link ComprobanteVentaBuilder}, {@link ComprobanteAnulacionBuilder}) las validaciones
 * específicas. El {@link ComprobanteDirector} decide el orden de los pasos a partir de una venta.
 */
public abstract class ComprobanteBuilder {

    protected String numero;
    protected String empresa;
    protected String ruc;
    protected LocalDateTime fecha;
    protected String cliente = "Cliente general";
    protected String documentoCliente;
    protected String vendedor;
    protected String estado;
    protected final List<LineaComprobante> lineas = new ArrayList<>();
    protected BigDecimal subtotal;
    protected BigDecimal descuento = BigDecimal.ZERO;
    protected BigDecimal impuesto = BigDecimal.ZERO;
    protected BigDecimal total;
    protected String motivo;
    protected String referencia;

    public ComprobanteBuilder numero(String numero) { this.numero = numero; return this; }
    public ComprobanteBuilder empresa(String empresa, String ruc) { this.empresa = empresa; this.ruc = ruc; return this; }
    public ComprobanteBuilder fecha(LocalDateTime fecha) { this.fecha = fecha; return this; }
    public ComprobanteBuilder vendedor(String vendedor) { this.vendedor = vendedor; return this; }
    public ComprobanteBuilder estado(String estado) { this.estado = estado; return this; }

    public ComprobanteBuilder cliente(String nombre, String documento) {
        if (nombre != null && !nombre.isBlank()) this.cliente = nombre;
        this.documentoCliente = documento;
        return this;
    }

    public ComprobanteBuilder agregarLinea(String descripcion, int cantidad, BigDecimal precioUnitario, BigDecimal subtotalLinea) {
        lineas.add(new LineaComprobante(descripcion, cantidad, precioUnitario, subtotalLinea));
        return this;
    }

    public ComprobanteBuilder totales(BigDecimal subtotal, BigDecimal descuento, BigDecimal impuesto, BigDecimal total) {
        this.subtotal = subtotal;
        this.descuento = descuento == null ? BigDecimal.ZERO : descuento;
        this.impuesto = impuesto == null ? BigDecimal.ZERO : impuesto;
        this.total = total;
        return this;
    }

    public ComprobanteBuilder motivo(String motivo) { this.motivo = motivo; return this; }
    public ComprobanteBuilder referencia(String referencia) { this.referencia = referencia; return this; }

    /** Tipo concreto que produce este builder. */
    protected abstract TipoComprobante tipo();

    /** Validaciones propias de cada tipo de comprobante. */
    protected abstract void validarEspecifico(List<String> errores);

    /** Valida todo y entrega un comprobante inmutable (o lanza IllegalStateException con la lista de errores). */
    public final Comprobante build() {
        List<String> errores = new ArrayList<>();
        requerido(numero, "número", errores);
        requerido(empresa, "empresa", errores);
        requerido(vendedor, "vendedor", errores);
        requerido(estado, "estado", errores);
        if (fecha == null) errores.add("la fecha es obligatoria");
        if (subtotal == null || total == null) {
            errores.add("los totales son obligatorios");
        } else {
            BigDecimal sumaLineas = lineas.stream().map(LineaComprobante::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (sumaLineas.compareTo(subtotal) != 0) errores.add("el subtotal no coincide con la suma de las líneas");
            if (subtotal.subtract(descuento).add(impuesto).compareTo(total) != 0) {
                errores.add("el total no coincide con subtotal - descuento + impuesto");
            }
            if (total.signum() < 0) errores.add("el total no puede ser negativo");
        }
        validarEspecifico(errores);
        if (!errores.isEmpty()) {
            throw new IllegalStateException("Comprobante inválido: " + String.join("; ", errores));
        }
        return new Comprobante(tipo(), numero, empresa, ruc, fecha, cliente, documentoCliente, vendedor, estado,
                lineas, subtotal, descuento, impuesto, total, motivo, referencia);
    }

    private static void requerido(String valor, String campo, List<String> errores) {
        if (valor == null || valor.isBlank()) errores.add("el campo " + campo + " es obligatorio");
    }
}
