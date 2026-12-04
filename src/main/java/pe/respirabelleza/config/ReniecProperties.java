package pe.respirabelleza.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Consulta de identidad por DNI (prefijo {@code reniec.}), heredada de EstéticaPlus.
 *
 * <p>Por defecto se usa el proveedor de <b>pruebas</b> (datos ficticios para
 * los DNI 10000001 a 10000005). Para un proveedor real autorizado se configuran
 * por variables de entorno, nunca en el código:
 * {@code RENIEC_PROVEEDOR=http}, {@code RENIEC_API_URL=https://.../dni/{dni}},
 * {@code RENIEC_API_TOKEN=...}.
 *
 * @param proveedor              {@code pruebas} | {@code http}
 * @param urlTemplate            URL del proveedor con el marcador {@code {dni}}
 * @param token                  token Bearer del proveedor (solo en el servidor)
 * @param nombreProveedor        nombre mostrado al usuario como fuente del dato
 * @param connectTimeoutMs       tiempo máximo de conexión
 * @param readTimeoutMs          tiempo máximo de respuesta
 * @param maxConsultasPorMinuto  límite por IP (protege la cuota del proveedor)
 * @param publico                permite autocompletar por DNI en el registro de la página web
 *                               con un proveedor REAL (con el de pruebas siempre está permitido).
 *                               Por defecto {@code false}: un buscador público de nombres por DNI
 *                               expondría datos personales.
 */
@ConfigurationProperties(prefix = "reniec")
public record ReniecProperties(
        String proveedor,
        String urlTemplate,
        String token,
        String nombreProveedor,
        int connectTimeoutMs,
        int readTimeoutMs,
        int maxConsultasPorMinuto,
        boolean publico) {

    public ReniecProperties {
        if (proveedor == null || proveedor.isBlank()) proveedor = "pruebas";
        if (nombreProveedor == null || nombreProveedor.isBlank()) nombreProveedor = "Proveedor DNI";
        if (connectTimeoutMs <= 0) connectTimeoutMs = 3000;
        if (readTimeoutMs <= 0) readTimeoutMs = 5000;
        if (maxConsultasPorMinuto <= 0) maxConsultasPorMinuto = 20;
    }
}
