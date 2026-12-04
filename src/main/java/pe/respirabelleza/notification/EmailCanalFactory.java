package pe.respirabelleza.notification;

import org.springframework.mail.javamail.JavaMailSender;

/** Familia EMAIL: notificador SMTP + formato HTML. */
public class EmailCanalFactory implements CanalNotificacionFactory {

    private final JavaMailSender mailSender;
    private final String remitente;

    public EmailCanalFactory(JavaMailSender mailSender, String remitente) {
        this.mailSender = mailSender;
        this.remitente = remitente;
    }

    @Override
    public Notificador crearNotificador() { return new NotificadorEmail(mailSender, remitente); }

    @Override
    public FormateadorMensaje crearFormateador() { return new FormateadorHtml(); }
}
