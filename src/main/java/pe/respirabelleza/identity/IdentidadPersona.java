package pe.respirabelleza.identity;

/** Modelo INTERNO de identidad: el resto del sistema solo conoce esta forma. */
public record IdentidadPersona(String dni, String nombres, String apellidoPaterno, String apellidoMaterno) {

    public String nombreCompleto() {
        return (nombres + " " + apellidoPaterno + " " + (apellidoMaterno == null ? "" : apellidoMaterno)).trim();
    }

    /** "ANA LUCÍA DE LA CRUZ" → "Ana Lucía de la Cruz" (formato para mostrar y guardar). */
    public String nombreFormateado() {
        java.util.Locale es = java.util.Locale.forLanguageTag("es-PE");
        java.util.Set<String> particulas = java.util.Set.of("de", "del", "la", "las", "los", "y");
        StringBuilder sb = new StringBuilder();
        for (String w : nombreCompleto().toLowerCase(es).split("\\s+")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(sb.length() > 0 && particulas.contains(w) ? w : w.substring(0, 1).toUpperCase(es) + w.substring(1));
        }
        return sb.toString();
    }
}
