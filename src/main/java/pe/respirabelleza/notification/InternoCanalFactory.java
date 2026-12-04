package pe.respirabelleza.notification;

/** Familia INTERNA: registro en el log del servidor + texto plano. */
public class InternoCanalFactory implements CanalNotificacionFactory {

    @Override
    public Notificador crearNotificador() { return new NotificadorRegistroInterno(); }

    @Override
    public FormateadorMensaje crearFormateador() { return new FormateadorTextoPlano(); }
}
