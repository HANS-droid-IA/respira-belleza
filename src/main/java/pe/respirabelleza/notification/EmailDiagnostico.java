package pe.respirabelleza.notification;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.internet.MimeMessage;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.config.AppProperties;

/**
 * Verificación del correo desde la intranet: servidor SMTP (Brevo), usuario y clave, remitente
 * y envío de un correo de prueba. Traduce los errores de SMTP a mensajes claros.
 */
@Service
public class EmailDiagnostico {

    static final String REMITENTE_PREDETERMINADO = "no-reply@respirabelleza.com";

    private final ObjectProvider<JavaMailSender> mail;
    private final Environment env;
    private final AppProperties app;

    public EmailDiagnostico(ObjectProvider<JavaMailSender> mail, Environment env, AppProperties app) {
        this.mail = mail;
        this.env = env;
        this.app = app;
    }

    public Map<String, Object> verificar() {
        Map<String, Object> out = new LinkedHashMap<>();
        String host = env.getProperty("spring.mail.host", "");
        String user = env.getProperty("spring.mail.username", "");
        out.put("servidor", host.isBlank() ? null : host + ":" + env.getProperty("spring.mail.port", "587"));
        out.put("usuario", user.isBlank() ? null : user);
        out.put("clave", !env.getProperty("spring.mail.password", "").isBlank());
        out.put("remitente", app.mailFrom());
        boolean predeterminado = app.mailFrom().contains(REMITENTE_PREDETERMINADO);
        out.put("remitente_configurado", !predeterminado);
        if (predeterminado) {
            out.put("remitente_aviso", "Falta tu remitente: escribe en config/application.properties la línea "
                    + "app.mail-from=tucorreo@... con un correo VERIFICADO en Brevo (Senders). Sin eso Brevo no entrega los correos.");
        }
        JavaMailSender sender = host.isBlank() ? null : mail.getIfAvailable();
        if (sender == null) {
            out.put("conexion", Map.of("ok", false, "error", "No hay servidor SMTP configurado (spring.mail.host)."));
            return out;
        }
        try {
            if (sender instanceof JavaMailSenderImpl impl) impl.testConnection();
            out.put("conexion", Map.of("ok", true, "detalle", "Conectado y autenticado en " + host + "."));
        } catch (Exception e) {
            out.put("conexion", Map.of("ok", false, "error", explicar(e)));
        }
        return out;
    }

    /** Envía un correo de prueba (HTML + texto) a la dirección indicada. */
    public Map<String, Object> probar(String to) {
        String destino = to == null ? "" : to.trim();
        if (!Body.EMAIL.matcher(destino).matches()) {
            throw new AppException(400, "VALIDATION", "Escribe un correo válido.", Map.of("field", "to"));
        }
        JavaMailSender sender = env.getProperty("spring.mail.host", "").isBlank() ? null : mail.getIfAvailable();
        if (sender == null) throw AppException.badRequest("No hay servidor SMTP configurado (spring.mail.host).", "MAIL_OFF");
        try {
            MimeMessage msg = sender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, StandardCharsets.UTF_8.name());
            h.setFrom(app.mailFrom());
            h.setTo(destino);
            h.setSubject("Respira Belleza · Correo de prueba");
            h.setText("Este es un correo de prueba de Respira Belleza. Si lo recibiste, el correo está bien configurado.",
                    """
                    <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#163a47">
                      <h2 style="color:#216e88">Respira Belleza</h2>
                      <p>✅ Este es un <b>correo de prueba</b>. Si lo recibiste, los avisos por correo
                         (bienvenida, confirmación de citas y códigos de recuperación) están funcionando.</p>
                      <p style="color:#666;font-size:12px">Enviado desde %s</p>
                    </div>""".formatted(org.springframework.web.util.HtmlUtils.htmlEscape(app.mailFrom())));
            sender.send(msg);
            return Map.of("ok", true, "to", destino, "from", app.mailFrom());
        } catch (Exception e) {
            throw new AppException(502, "MAIL_ERROR", explicar(e));
        }
    }

    /** Errores frecuentes de SMTP (Brevo, Gmail) → explicación accionable. */
    public static String explicar(Throwable e) {
        StringBuilder all = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) {
            all.append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append(" | ");
        }
        String s = all.toString();
        String l = s.toLowerCase();
        String detalle = s.length() > 160 ? s.substring(0, 160) + "…" : s;
        if (l.contains("authenticationfailed") || l.contains("535") || l.contains("authentication failed")) {
            return "El servidor rechazó el usuario o la clave SMTP: revisa spring.mail.username y spring.mail.password (clave SMTP de Brevo).";
        }
        if (l.contains("sender") && (l.contains("not valid") || l.contains("invalid") || l.contains("verif") || l.contains("not allowed"))) {
            return "Brevo rechazó el remitente: verifica ese correo en Brevo → Senders y ponlo en app.mail-from.";
        }
        if (l.contains("unknownhost") || l.contains("connectexception") || l.contains("couldn't connect") || l.contains("timed out")) {
            return "No se pudo conectar al servidor SMTP: revisa la conexión a internet, spring.mail.host y el puerto (587).";
        }
        if (l.contains("invalid addresses") || l.contains("sendfailed")) {
            return "La dirección de destino no es válida o fue rechazada. [" + detalle + "]";
        }
        return "No se pudo enviar el correo. [" + detalle + "]";
    }
}
