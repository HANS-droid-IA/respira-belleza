package pe.respirabelleza.common;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Envoltorio tipado sobre el cuerpo JSON de una petición.
 *
 * <p>El frontend envía los valores de los formularios como texto (p. ej.
 * {@code "shift_hours": "8"}); esta clase centraliza la conversión, la
 * limpieza y la validación básica para que los servicios trabajen con tipos.
 */
public final class Body {

    public static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    public static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9._-]{3,30}$");

    private final Map<String, ?> data;

    private Body(Map<String, ?> data) { this.data = data == null ? Map.of() : data; }

    public static Body of(Map<String, ?> data) { return new Body(data); }

    /** ¿El campo viene con un valor no vacío? */
    public boolean has(String key) {
        Object v = data.get(key);
        return v != null && !(v instanceof String s && s.isBlank());
    }

    /** ¿El campo viene en el JSON (aunque esté vacío)? */
    public boolean present(String key) { return data.containsKey(key); }

    /** Texto recortado; {@code null} si falta o está vacío. */
    public String str(String key) {
        Object v = data.get(key);
        if (v == null) return null;
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    /** Texto recortado y limitado a {@code max} caracteres (defensa ante payloads enormes). */
    public String str(String key, int max) {
        String s = str(key);
        return s == null ? null : (s.length() > max ? s.substring(0, max) : s);
    }

    /** Texto sin recortar (contraseñas: los espacios cuentan). */
    public String raw(String key) {
        Object v = data.get(key);
        return v == null ? null : v.toString();
    }

    /** Número decimal o {@code null}. */
    public Double num(String key) {
        Object v = data.get(key);
        if (v == null) return null;
        if (v instanceof Number n) return n.doubleValue();
        String s = v.toString().trim();
        if (s.isEmpty()) return null;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            throw AppException.badRequest("Valor numérico inválido en '" + key + "'", "VALIDATION");
        }
    }

    /** Identificador entero o {@code null}. */
    public Long id(String key) {
        Double d = num(key);
        return d == null ? null : d.longValue();
    }

    /** Booleano o {@code null} (acepta true/false, 1/0). */
    public Boolean bool(String key) {
        Object v = data.get(key);
        if (v == null) return null;
        if (v instanceof Boolean b) return b;
        String s = v.toString().trim();
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    /** Exige que los campos indicados vengan con valor. */
    public Body require(String... keys) {
        List<String> missing = Arrays.stream(keys).filter(k -> !has(k)).toList();
        if (!missing.isEmpty()) {
            throw AppException.badRequest("Faltan campos obligatorios: " + String.join(", ", missing), "VALIDATION");
        }
        return this;
    }

    /**
     * Política de contraseñas: 8 a 72 caracteres (límite de BCrypt), con
     * mayúscula, minúscula y número.
     */
    public static void assertStrongPassword(String pwd) {
        if (pwd == null || pwd.length() < 8 || pwd.length() > 72
                || !pwd.matches(".*[A-Z].*") || !pwd.matches(".*[a-z].*") || !pwd.matches(".*\\d.*")) {
            throw AppException.badRequest(
                    "La contraseña debe tener entre 8 y 72 caracteres, con mayúscula, minúscula y número.",
                    "WEAK_PASSWORD");
        }
    }
}
