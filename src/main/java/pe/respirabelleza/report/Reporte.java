package pe.respirabelleza.report;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Resultado tabular de un reporte, listo para JSON o CSV.
 *
 * @param title   título
 * @param from    desde (incluido)
 * @param to      hasta (incluido)
 * @param columns nombres de columna
 * @param rows    filas (como mapas columna → valor)
 */
public record Reporte(String title, LocalDate from, LocalDate to, List<String> columns, List<Map<String, Object>> rows) {

    /** Exporta a CSV (separador ';' para Excel en español; protege contra inyección de fórmulas). */
    public String toCsv() {
        StringBuilder sb = new StringBuilder("﻿");                      // BOM: Excel detecta UTF-8
        sb.append(String.join(";", columns)).append("\r\n");
        for (Map<String, Object> r : rows) {
            for (int i = 0; i < columns.size(); i++) {
                if (i > 0) sb.append(';');
                sb.append(cell(r.get(columns.get(i))));
            }
            sb.append("\r\n");
        }
        return sb.toString();
    }

    private static String cell(Object v) {
        if (v == null) return "";
        String s = v.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 && !(v instanceof Number)) s = "'" + s;
        if (s.contains(";") || s.contains("\"") || s.contains("\n")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
