package pe.respirabelleza.notification;

/** Producto A de la Abstract Factory: envía un mensaje por un canal concreto. */
public interface Notificador {
    void enviar(String destinatario, String asunto, String cuerpo);
    String canal();
}
