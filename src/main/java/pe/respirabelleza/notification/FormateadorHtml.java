package pe.respirabelleza.notification;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

/** Formato de la familia EMAIL (colores de Respira Belleza; todo valor se escapa). */
public class FormateadorHtml implements FormateadorMensaje {

    @Override
    public String formatear(Mensaje m) {
        StringBuilder sb = new StringBuilder()
                .append("<div style=\"font-family:Arial,sans-serif;color:#1f2937;max-width:560px;margin:auto;border:1px solid #e1e8eb;border-radius:14px;overflow:hidden\">")
                .append("<div style=\"background:#216e88;color:#fff;padding:18px 22px\"><div style=\"font-size:12px;letter-spacing:2px;color:#fab756\">RESPIRA BELLEZA</div>")
                .append("<h2 style=\"margin:6px 0 0\">").append(htmlEscape(m.titulo())).append("</h2></div><div style=\"padding:20px 22px\">");
        if (m.saludo() != null) sb.append("<p style=\"font-size:15px\">").append(htmlEscape(m.saludo())).append("</p>");
        if (m.datos() != null && !m.datos().isEmpty()) {
            sb.append("<table style=\"width:100%;border-collapse:collapse;margin:8px 0 16px\">");
            m.datos().forEach((k, v) -> sb.append("<tr><td style=\"padding:6px 10px 6px 0;color:#7e939b;white-space:nowrap\">")
                    .append(htmlEscape(k)).append("</td><td style=\"padding:6px 0;font-weight:bold\">")
                    .append(htmlEscape(v == null ? "" : v)).append("</td></tr>"));
            sb.append("</table>");
        }
        if (m.acciones() != null && !m.acciones().isEmpty()) {
            sb.append("<div style=\"background:#e7f1f4;border-radius:10px;padding:12px 16px\"><b style=\"color:#216e88\">Lo que puedes hacer</b><ul style=\"margin:8px 0 0;padding-left:18px\">");
            m.acciones().forEach(a -> sb.append("<li style=\"margin:4px 0\">").append(htmlEscape(a)).append("</li>"));
            sb.append("</ul></div>");
        }
        if (m.pie() != null) sb.append("<p style=\"color:#7e939b;font-size:12px;margin-top:18px\">").append(htmlEscape(m.pie())).append("</p>");
        return sb.append("</div></div>").toString();
    }
}
