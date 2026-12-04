package pe.respirabelleza.sales.receipt;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

import org.springframework.http.MediaType;

/** Producto concreto: comprobante en texto de 48 columnas (impresora térmica). */
public class GeneradorComprobanteTexto implements GeneradorComprobante {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final String LINEA = "-".repeat(48) + "\n";

    @Override
    public String generar(Comprobante c) {
        StringBuilder sb = new StringBuilder();
        sb.append(c.getEmpresa().toUpperCase()).append('\n');
        if (c.getRuc() != null && !c.getRuc().isBlank()) sb.append("RUC ").append(c.getRuc()).append('\n');
        sb.append(c.getTipo().getTitulo()).append(" N° ").append(c.getNumero()).append('\n')
                .append("Documento interno - no válido como comprobante tributario\n").append(LINEA)
                .append("Fecha    : ").append(c.getFecha().format(FMT)).append('\n')
                .append("Cliente  : ").append(c.getCliente()).append('\n');
        if (c.getDocumentoCliente() != null) sb.append("DNI      : ").append(c.getDocumentoCliente()).append('\n');
        sb.append("Vendedor : ").append(c.getVendedor()).append('\n')
                .append("Estado   : ").append(c.getEstado()).append('\n').append(LINEA);
        for (LineaComprobante l : c.getLineas()) {
            sb.append(String.format("%-26.26s %3d x %7.2f = %8.2f%n", l.descripcion(), l.cantidad(),
                    l.precioUnitario(), l.subtotal()));
        }
        sb.append(LINEA)
                .append(String.format("%-36s S/ %8.2f%n", "SUBTOTAL", c.getSubtotal()))
                .append(String.format("%-36s S/ %8.2f%n", "DESCUENTO", c.getDescuento()))
                .append(String.format("%-36s S/ %8.2f%n", "IMPUESTO", c.getImpuesto()))
                .append(String.format("%-36s S/ %8.2f%n", "TOTAL", c.getTotal()));
        if (c.getMotivo() != null) sb.append(LINEA).append("Motivo de anulación: ").append(c.getMotivo()).append('\n');
        if (c.getReferencia() != null) sb.append("Referencia: ").append(c.getReferencia()).append('\n');
        return sb.append(LINEA).append("Gracias por confiar en Respira Belleza\n").toString();
    }

    @Override
    public MediaType tipoContenido() { return new MediaType("text", "plain", StandardCharsets.UTF_8); }

    @Override
    public String extension() { return "txt"; }
}
