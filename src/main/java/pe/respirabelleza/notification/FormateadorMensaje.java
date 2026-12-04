package pe.respirabelleza.notification;

import java.util.List;
import java.util.Map;

/** Producto B de la Abstract Factory: da formato al mensaje según el canal. */
public interface FormateadorMensaje {

    /** Formato completo: saludo, datos, acciones disponibles y pie. */
    String formatear(Mensaje m);

    /** Compatibilidad: título + datos (usado por el aviso de ventas). */
    default String formatear(String titulo, Map<String, String> datos) {
        return formatear(new Mensaje(titulo, null, datos, List.of(), null));
    }
}
