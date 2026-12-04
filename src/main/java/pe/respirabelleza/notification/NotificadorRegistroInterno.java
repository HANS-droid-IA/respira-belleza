package pe.respirabelleza.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Canal de desarrollo: escribe la notificación en el log del servidor (sin SMTP). */
public class NotificadorRegistroInterno implements Notificador {

    private static final Logger log = LoggerFactory.getLogger(NotificadorRegistroInterno.class);

    @Override
    public void enviar(String destinatario, String asunto, String cuerpo) {
        log.info("[NOTIFICACIÓN INTERNA] para={} | asunto={}\n{}", destinatario, asunto, cuerpo);
    }

    @Override
    public String canal() { return "INTERNO"; }
}
