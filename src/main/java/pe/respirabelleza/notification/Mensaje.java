package pe.respirabelleza.notification;

import java.util.List;
import java.util.Map;

/**
 * Contenido de una notificación, independiente del canal. Cada formateador
 * (HTML para correo, texto plano interno)
 * lo presenta a su manera.
 *
 * @param titulo   asunto / encabezado
 * @param saludo   primera línea ("Hola Ana, tu cita quedó reservada.")
 * @param datos    pares etiqueta → valor (fecha, hora, especialista...)
 * @param acciones lo que la persona puede hacer a continuación
 * @param pie      línea final (dirección, horario)
 */
public record Mensaje(String titulo, String saludo, Map<String, String> datos, List<String> acciones, String pie) { }
