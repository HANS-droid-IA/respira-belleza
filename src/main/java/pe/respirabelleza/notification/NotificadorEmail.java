package pe.respirabelleza.notification;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/**
 * Notificador SMTP (por ejemplo Gmail: smtp.gmail.com:587 con contraseña de aplicación).
 * Si falla lanza {@link NotificacionException}: quien lo usa registra el error y continúa.
 */
public class NotificadorEmail implements Notificador {

    private static final Logger log = LoggerFactory.getLogger(NotificadorEmail.class);

    private final JavaMailSender mailSender;
    private final String remitente;

    public NotificadorEmail(JavaMailSender mailSender, String remitente) {
        this.mailSender = mailSender;
        this.remitente = remitente;
    }

    @Override
    public void enviar(String destinatario, String asunto, String cuerpo) {
        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensaje, StandardCharsets.UTF_8.name());
            helper.setFrom(remitente);
            helper.setTo(destinatario);
            helper.setSubject(asunto);
            helper.setText(cuerpo, true);
            mailSender.send(mensaje);
        } catch (MessagingException | MailException e) {
            log.warn("No se pudo enviar el correo '{}': {}", asunto, e.getMessage());
            throw new NotificacionException("Correo no enviado: " + e.getMessage(), e);
        }
    }

    @Override
    public String canal() { return "EMAIL"; }
}
