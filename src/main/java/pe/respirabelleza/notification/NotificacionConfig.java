package pe.respirabelleza.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;

import pe.respirabelleza.config.AppProperties;

/**
 * Elige las familias concretas de la Abstract Factory.
 * <ul>
 *   <li>Correo: real si hay SMTP configurado (spring.mail.host, por ejemplo Gmail); si no, modo demostración.</li>
 * </ul>
 */
@Configuration
public class NotificacionConfig {

    private static final Logger log = LoggerFactory.getLogger(NotificacionConfig.class);

    /** Canales disponibles para el servicio de notificaciones (null = sin credenciales → simulado). */
    public record Canales(CanalNotificacionFactory email, CanalNotificacionFactory interno, boolean emailReal) { }

    @Bean
    public Canales canalesNotificacion(ObjectProvider<JavaMailSender> mailSender, Environment env, AppProperties app) {
        String host = env.getProperty("spring.mail.host");
        JavaMailSender sender = host == null || host.isBlank() ? null : mailSender.getIfAvailable();
        boolean emailReal = sender != null;
        log.info("Notificaciones · correo: {} · remitente: {}",
                emailReal ? "SMTP " + host : "modo demostración (configure spring.mail.*)", app.mailFrom());
        return new Canales(emailReal ? new EmailCanalFactory(sender, app.mailFrom()) : null,
                new InternoCanalFactory(), emailReal);
    }

    /** Familia usada por el aviso de ventas (Decorator): correo si hay SMTP, si no registro interno. */
    @Bean
    @Primary
    public CanalNotificacionFactory canalNotificacionFactory(Canales canales, @Value("${notificaciones.canal:INTERNO}") String canal) {
        if ("EMAIL".equalsIgnoreCase(canal) && canales.email() != null) return canales.email();
        return canales.interno();
    }
}
