package pe.respirabelleza.notification;

/** Formato de la familia INTERNA (y versión legible que se guarda en "AHOMnotificacion"). */
public class FormateadorTextoPlano implements FormateadorMensaje {

    @Override
    public String formatear(Mensaje m) {
        StringBuilder sb = new StringBuilder("== ").append(m.titulo()).append(" ==\n");
        if (m.saludo() != null) sb.append(m.saludo()).append("\n\n");
        if (m.datos() != null) m.datos().forEach((k, v) -> sb.append(k).append(": ").append(v == null ? "" : v).append('\n'));
        if (m.acciones() != null && !m.acciones().isEmpty()) {
            sb.append("\nLo que puedes hacer:\n");
            m.acciones().forEach(a -> sb.append("• ").append(a).append('\n'));
        }
        if (m.pie() != null) sb.append('\n').append(m.pie()).append('\n');
        return sb.toString();
    }
}
