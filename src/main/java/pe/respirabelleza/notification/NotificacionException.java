package pe.respirabelleza.notification;

/** Fallo al entregar un aviso por un canal (se registra; nunca revierte la operación de negocio). */
public class NotificacionException extends RuntimeException {
    public NotificacionException(String message, Throwable cause) { super(message, cause); }
    public NotificacionException(String message) { super(message); }
}
