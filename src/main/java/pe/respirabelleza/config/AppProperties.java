package pe.respirabelleza.config;

import java.time.Duration;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Parámetros propios del sistema (prefijo {@code app.} en application.yml).
 *
 * <p>Patrón <b>Configuration Object</b>: un único objeto inmutable y tipado
 * reemplaza las lecturas sueltas de variables de entorno.
 *
 * @param url               URL pública (se usa en el enlace del correo de recuperación)
 * @param timezone          zona horaria de la clínica
 * @param jwtSecret         secreto HS256 (mín. 32 caracteres); vacío = aleatorio por arranque
 * @param jwtExpiration     vigencia de la sesión
 * @param maxLoginAttempts  intentos fallidos con los que se bloquea la cuenta (4: al 4.º intento)
 * @param resetTokenMinutes vigencia del enlace de recuperación
 * @param uploadsDir        carpeta privada de adjuntos de historiales
 * @param demoData          cargar datos de demostración en una base vacía
 * @param initialPassword   contraseña del primer gerente en una base vacía
 * @param mailFrom          remitente de los correos
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String url,
        String timezone,
        String jwtSecret,
        Duration jwtExpiration,
        int maxLoginAttempts,
        int resetTokenMinutes,
        String uploadsDir,
        boolean demoData,
        String initialPassword,
        String mailFrom) {

    public AppProperties {
        // Remitente vacío en la configuración → el predeterminado (evita correos sin "From")
        if (mailFrom == null || mailFrom.isBlank()) mailFrom = "Respira Belleza <no-reply@respirabelleza.com>";
        else if (!mailFrom.contains("<") && mailFrom.contains("@")) mailFrom = "Respira Belleza <" + mailFrom.trim() + ">";
    }

    public ZoneId zone() {
        return ZoneId.of(timezone == null || timezone.isBlank() ? "America/Lima" : timezone);
    }
}
