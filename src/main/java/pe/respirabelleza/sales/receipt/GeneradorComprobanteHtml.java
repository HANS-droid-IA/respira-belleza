package pe.respirabelleza.sales.receipt;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

import org.springframework.http.MediaType;

/** Producto concreto: comprobante HTML autónomo con los colores de Respira Belleza. */
public class GeneradorComprobanteHtml implements GeneradorComprobante {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    @Override
    public String generar(Comprobante c) {
        StringBuilder sb = new StringBuilder("<!DOCTYPE html><html lang=\"es\"><head><meta charset=\"UTF-8\">")
                .append("<title>").append(htmlEscape(c.getNumero())).append("</title><style>")
                .append("body{font-family:Arial,sans-serif;color:#1f2937;max-width:640px;margin:24px auto;padding:0 16px}")
                .append("h1{color:#216e88;margin:0}h2{color:#b07a12;font-size:16px}")
                .append(".bar{height:4px;background:linear-gradient(90deg,#216e88,#fab756);border-radius:4px;margin:8px 0 16px}")
                .append("table{width:100%;border-collapse:collapse}td,th{padding:6px;border-bottom:1px solid #e5e7eb;text-align:left}")
                .append(".r{text-align:right}.tot{font-weight:bold;font-size:18px;color:#216e88}</style></head><body>")
                .append("<h1>").append(htmlEscape(c.getEmpresa())).append("</h1>");
        if (c.getRuc() != null && !c.getRuc().isBlank()) sb.append("<div>RUC ").append(htmlEscape(c.getRuc())).append("</div>");
        sb.append("<div class=\"bar\"></div><h2>").append(htmlEscape(c.getTipo().getTitulo())).append(" N° ")
                .append(htmlEscape(c.getNumero())).append("</h2>")
                .append("<p><small>Documento interno - no válido como comprobante tributario</small></p><p>")
                .append("Fecha: ").append(c.getFecha().format(FMT)).append("<br>")
                .append("Cliente: ").append(htmlEscape(c.getCliente()));
        if (c.getDocumentoCliente() != null) sb.append(" (DNI ").append(htmlEscape(c.getDocumentoCliente())).append(')');
        sb.append("<br>Vendedor: ").append(htmlEscape(c.getVendedor()))
                .append("<br>Estado: ").append(htmlEscape(c.getEstado())).append("</p>")
                .append("<table><tr><th>Producto</th><th class=\"r\">Cant.</th><th class=\"r\">P. unit.</th><th class=\"r\">Subtotal</th></tr>");
        for (LineaComprobante l : c.getLineas()) {
            sb.append("<tr><td>").append(htmlEscape(l.descripcion())).append("</td><td class=\"r\">")
                    .append(l.cantidad()).append("</td><td class=\"r\">").append(l.precioUnitario())
                    .append("</td><td class=\"r\">").append(l.subtotal()).append("</td></tr>");
        }
        sb.append("</table><p class=\"r\">Subtotal: S/ ").append(c.getSubtotal())
                .append("<br>Descuento: S/ ").append(c.getDescuento())
                .append("<br>Impuesto: S/ ").append(c.getImpuesto())
                .append("<br><span class=\"tot\">Total: S/ ").append(c.getTotal()).append("</span></p>");
        if (c.getMotivo() != null) {
            sb.append("<p><strong>Motivo de anulación:</strong> ").append(htmlEscape(c.getMotivo())).append("</p>");
        }
        if (c.getReferencia() != null) sb.append("<p>Referencia: ").append(htmlEscape(c.getReferencia())).append("</p>");
        return sb.append("</body></html>").toString();
    }

    @Override
    public MediaType tipoContenido() { return new MediaType("text", "html", StandardCharsets.UTF_8); }

    @Override
    public String extension() { return "html"; }
}
