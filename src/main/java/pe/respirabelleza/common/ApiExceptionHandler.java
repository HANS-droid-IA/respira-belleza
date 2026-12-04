package pe.respirabelleza.common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Manejador central de errores: todas las respuestas de error de la API
 * tienen la forma {@code {"error": {"code": "...", "message": "..."}}}.
 * Los errores no controlados devuelven 500 sin filtrar detalles internos.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(AppException.class)
    public ResponseEntity<Map<String, Object>> app(AppException e) {
        return error(e.status(), e.code(), e.getMessage(), e.extra());
    }

    /** Lanzada por {@code @PreAuthorize} cuando falta el permiso. */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> denied(AccessDeniedException e) {
        return error(403, "FORBIDDEN", "No tiene permisos para esta acción", Map.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> badJson(HttpMessageNotReadableException e) {
        return error(400, "BAD_JSON", "JSON mal formado", Map.of());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> tooBig(MaxUploadSizeExceededException e) {
        return error(400, "FILE_TOO_LARGE", "El archivo supera los 10 MB", Map.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> noRoute(NoResourceFoundException e) {
        return error(404, "NOT_FOUND", "Ruta no encontrada", Map.of());
    }

    /**
     * Violaciones de restricciones de PostgreSQL: duplicados, cruces de citas
     * (restricción de exclusión), una sola jornada abierta, etc.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> integrity(DataIntegrityViolationException e) {
        String msg = String.valueOf(e.getMostSpecificCause().getMessage());
        if (msg.contains("ex_ahomcita_cruce")) {
            return error(409, "CONFLICT", "El médico ya tiene una cita en ese horario", Map.of());
        }
        if (msg.contains("uq_ahomasistencia_abierta")) {
            return error(409, "CONFLICT", "Ya registraste tu ingreso. Marca primero tu salida.", Map.of());
        }
        // Última línea de defensa contra perfiles duplicados (si dos personas registran a la vez)
        Map<String, String[]> duplicados = Map.of(
                "uq_ahomcuenta_username", new String[] {"username", "Ya existe un perfil con ese nombre de usuario."},
                "uq_ahomcuenta_email", new String[] {"email", "Ya existe un perfil con ese correo."},
                "uq_ahomcuenta_dni", new String[] {"dni", "Ya existe un perfil del personal con ese DNI."},
                "uq_ahompaciente_dni", new String[] {"dni", "Ya existe un paciente con ese documento."},
                "uq_ahomportal_email", new String[] {"email", "Ya existe una cuenta web con ese correo."},
                "uq_ahomproducto_sku", new String[] {"sku", "Ya existe un producto con ese SKU."},
                "uq_ahomtratamiento_nombre", new String[] {"name", "Ya existe un tratamiento con ese nombre."});
        for (var d : duplicados.entrySet()) {
            if (msg.contains(d.getKey())) {
                return error(409, "DUPLICATE", d.getValue()[1], Map.of("field", d.getValue()[0]));
            }
        }
        log.warn("Restricción violada: {}", msg);
        return error(409, "CONSTRAINT", "El dato viola una restricción (duplicado o inválido)", Map.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> unexpected(Exception e) {
        // Errores HTTP estándar de Spring (método no permitido, parámetro faltante...)
        if (e instanceof org.springframework.web.ErrorResponse er) {
            int status = er.getStatusCode().value();
            return error(status, "HTTP_" + status, "Solicitud no válida", Map.of());
        }
        log.error("Error no controlado", e);
        return error(500, "INTERNAL", "Error interno del servidor", Map.of());
    }

    private static ResponseEntity<Map<String, Object>> error(int status, String code, String message,
                                                            Map<String, Object> extra) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        body.putAll(extra);
        return ResponseEntity.status(status).body(Map.of("error", body));
    }
}
