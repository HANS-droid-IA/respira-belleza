package pe.respirabelleza.notification;

import java.util.Map;

/**
 * PATRÓN ABSTRACT FACTORY — portado de EstéticaPlus.
 *
 * <p><b>Problema:</b> cada canal de notificación necesita una FAMILIA de objetos
 * compatibles (un notificador y un formateador). Mezclar un formato HTML con el
 * registro interno produciría mensajes ilegibles.
 *
 * <p><b>Solución:</b> esta interfaz crea la familia completa; cada fábrica concreta
 * ({@link EmailCanalFactory}, {@link InternoCanalFactory}) garantiza
 * productos compatibles: correo ↔ HTML, interno ↔ texto plano.
 * Los clientes (p. ej. el decorador de notificación de ventas) solo conocen esta interfaz.
 */
public interface CanalNotificacionFactory {

    Notificador crearNotificador();

    FormateadorMensaje crearFormateador();

    /** Envía un mensaje completo con el formato propio del canal. */
    default void notificar(String destinatario, Mensaje mensaje) {
        crearNotificador().enviar(destinatario, mensaje.titulo(), crearFormateador().formatear(mensaje));
    }

    /** Operación de conveniencia que usa ambos productos de la familia. */
    default void notificar(String destinatario, String asunto, Map<String, String> datos) {
        String cuerpo = crearFormateador().formatear(asunto, datos);
        crearNotificador().enviar(destinatario, asunto, cuerpo);
    }
}
