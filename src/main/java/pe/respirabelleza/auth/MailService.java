package pe.respirabelleza.auth;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import jakarta.mail.internet.MimeMessage;

import pe.respirabelleza.config.AppProperties;

/**
 * Envío de correos.
 *
 * <p>Patrón <b>Adapter</b>: el resto del sistema llama a {@link #sendPasswordReset}
 * sin conocer el proveedor. Funciona con cualquier SMTP gratuito y cifrado
 * (Gmail con contraseña de aplicación, Brevo...). Si no hay SMTP configurado,
 * el enlace se escribe en el registro del servidor (modo desarrollo).
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final Environment env;
    private final AppProperties props;

    public MailService(ObjectProvider<JavaMailSender> sender, Environment env, AppProperties props) {
        this.sender = sender;
        this.env = env;
        this.props = props;
    }

    private boolean configured() {
        String host = env.getProperty("spring.mail.host");
        return host != null && !host.isBlank() && sender.getIfAvailable() != null;
    }

    public void sendPasswordReset(String to, String fullName, String link, int minutes) {
        if (!configured()) {
            log.warn("\n──── CORREO (SMTP no configurado) ────\nPara: {}\nEnlace de recuperación ({} min): {}\n"
                    + "──────────────────────────────────────", to, minutes, link);
            return;
        }
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto">
                  <h2 style="color:#216e88">Respira Belleza</h2>
                  <p>Hola <b>%s</b>,</p>
                  <p>Recibimos una solicitud para restablecer tu contraseña.
                     El enlace vence en <b>%d minutos</b> y solo puede usarse una vez.</p>
                  <p><a href="%s" style="background:#216e88;color:#fff;padding:12px 20px;border-radius:8px;
                     text-decoration:none">Restablecer contraseña</a></p>
                  <p style="color:#666;font-size:12px">Si no fuiste tú, ignora este correo y avisa a gerencia.</p>
                </div>""".formatted(HtmlUtils.htmlEscape(fullName), minutes, link);
        try {
            JavaMailSender mail = sender.getObject();
            MimeMessage msg = mail.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, StandardCharsets.UTF_8.name());   // multipart: versión HTML + texto
            h.setFrom(props.mailFrom());
            h.setTo(to);
            h.setSubject("Respira Belleza · Recuperación de contraseña");
            h.setText("Restablece tu contraseña (vence en " + minutes + " min): " + link, html);
            mail.send(msg);
        } catch (Exception e) {
            // No se revela al usuario si el correo falló (evita enumeración); queda en el registro.
            log.error("No se pudo enviar el correo de recuperación a {}", to, e);
        }
    }

    /** Código de 6 dígitos para desbloquear la cuenta y crear una nueva contraseña. */
    public void sendRecoveryCode(String to, String fullName, String code, int minutes, boolean porBloqueo, int maxIntentos) {
        if (!configured()) {
            log.warn("\n──── CORREO (SMTP no configurado) ────\nPara: {}\nCódigo de recuperación ({} min): {}\n"
                    + "──────────────────────────────────────", to, minutes, code);
            return;
        }
        String motivo = porBloqueo
                ? "Tu cuenta se bloqueó porque se ingresó una contraseña incorrecta " + maxIntentos + " veces."
                : "Recibimos una solicitud para restablecer tu contraseña.";
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#163a47">
                  <h2 style="color:#216e88;margin-bottom:4px">Respira Belleza</h2>
                  <p>Hola <b>%s</b>,</p>
                  <p>%s Usa este código para crear una nueva contraseña y desbloquear tu cuenta:</p>
                  <p style="font-size:34px;letter-spacing:10px;font-weight:bold;background:#e7f1f4;color:#103d4c;
                     padding:16px 0;text-align:center;border-radius:12px;margin:18px 0">%s</p>
                  <p>El código vence en <b>%d minutos</b> y solo sirve una vez.</p>
                  <p style="color:#666;font-size:12px">Si no fuiste tú, no compartas este código con nadie y avisa a la clínica:
                     alguien intentó entrar a tu cuenta.</p>
                </div>""".formatted(HtmlUtils.htmlEscape(fullName == null ? "" : fullName), HtmlUtils.htmlEscape(motivo), code, minutes);
        try {
            JavaMailSender mail = sender.getObject();
            MimeMessage msg = mail.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, StandardCharsets.UTF_8.name());   // multipart: versión HTML + texto
            h.setFrom(props.mailFrom());
            h.setTo(to);
            h.setSubject("Respira Belleza · Tu código de recuperación: " + code);
            h.setText(motivo + " Tu código de recuperación es " + code + " (vence en " + minutes + " minutos).", html);
            mail.send(msg);
            log.info("Código de recuperación enviado por correo");
        } catch (Exception e) {
            log.error("No se pudo enviar el código de recuperación", e);
        }
    }
}
