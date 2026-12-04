package pe.respirabelleza.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Error de negocio con código HTTP y código legible por máquina.
 *
 * <p>Los servicios lanzan esta excepción sin depender de la capa web;
 * {@link ApiExceptionHandler} la traduce a
 * {@code {"error": {"code": "...", "message": "...", ...extra}}}.
 */
public class AppException extends RuntimeException {

    private final int status;
    private final String code;
    private final Map<String, Object> extra;

    public AppException(int status, String code, String message) {
        this(status, code, message, Map.of());
    }

    public AppException(int status, String code, String message, Map<String, Object> extra) {
        super(message);
        this.status = status;
        this.code = code;
        this.extra = new LinkedHashMap<>(extra);
    }

    public int status() { return status; }
    public String code() { return code; }
    public Map<String, Object> extra() { return extra; }

    /* ── Fábricas de uso frecuente ── */
    public static AppException badRequest(String msg) { return new AppException(400, "BAD_REQUEST", msg); }
    public static AppException badRequest(String msg, String code) { return new AppException(400, code, msg); }
    public static AppException unauthorized(String msg, String code) { return new AppException(401, code, msg); }
    public static AppException forbidden(String msg) { return new AppException(403, "FORBIDDEN", msg); }
    public static AppException forbidden() { return forbidden("No tiene permisos para esta acción"); }
    public static AppException notFound(String msg) { return new AppException(404, "NOT_FOUND", msg); }
    public static AppException conflict(String msg) { return new AppException(409, "CONFLICT", msg); }
}
