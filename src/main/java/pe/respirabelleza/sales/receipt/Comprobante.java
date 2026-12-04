package pe.respirabelleza.sales.receipt;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Producto inmutable construido por un {@link ComprobanteBuilder}.
 * Su constructor es de paquete: solo el Builder puede crearlo (y lo valida antes).
 */
public final class Comprobante {

    private final TipoComprobante tipo;
    private final String numero;
    private final String empresa;
    private final String ruc;
    private final LocalDateTime fecha;
    private final String cliente;
    private final String documentoCliente;
    private final String vendedor;
    private final String estado;
    private final List<LineaComprobante> lineas;
    private final BigDecimal subtotal;
    private final BigDecimal descuento;
    private final BigDecimal impuesto;
    private final BigDecimal total;
    private final String motivo;
    private final String referencia;

    Comprobante(TipoComprobante tipo, String numero, String empresa, String ruc, LocalDateTime fecha, String cliente,
                String documentoCliente, String vendedor, String estado, List<LineaComprobante> lineas,
                BigDecimal subtotal, BigDecimal descuento, BigDecimal impuesto, BigDecimal total, String motivo,
                String referencia) {
        this.tipo = tipo;
        this.numero = numero;
        this.empresa = empresa;
        this.ruc = ruc;
        this.fecha = fecha;
        this.cliente = cliente;
        this.documentoCliente = documentoCliente;
        this.vendedor = vendedor;
        this.estado = estado;
        this.lineas = List.copyOf(lineas);
        this.subtotal = subtotal;
        this.descuento = descuento;
        this.impuesto = impuesto;
        this.total = total;
        this.motivo = motivo;
        this.referencia = referencia;
    }

    public TipoComprobante getTipo() { return tipo; }
    public String getNumero() { return numero; }
    public String getEmpresa() { return empresa; }
    public String getRuc() { return ruc; }
    public LocalDateTime getFecha() { return fecha; }
    public String getCliente() { return cliente; }
    public String getDocumentoCliente() { return documentoCliente; }
    public String getVendedor() { return vendedor; }
    public String getEstado() { return estado; }
    public List<LineaComprobante> getLineas() { return lineas; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getDescuento() { return descuento; }
    public BigDecimal getImpuesto() { return impuesto; }
    public BigDecimal getTotal() { return total; }
    public String getMotivo() { return motivo; }
    public String getReferencia() { return referencia; }
}
