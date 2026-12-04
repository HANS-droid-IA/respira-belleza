package pe.respirabelleza.identity;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import java.security.SecureRandom;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.config.ReniecProperties;

/**
 * Consulta de identidad por DNI. Depende del puerto {@link ConsultaIdentidadPort}
 * (Adapter), así que no conoce el formato del proveedor. La clave vive solo en el servidor.
 * Incluye un límite de consultas por minuto y por IP (ventana deslizante en memoria).
 */
@Service
public class IdentityService {

    private final ConsultaIdentidadPort port;
    private final ReniecProperties props;
    private final JdbcClient jdbc;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Deque<Long>> ventanas = new ConcurrentHashMap<>();

    public IdentityService(ConsultaIdentidadPort port, ReniecProperties props, JdbcClient jdbc) {
        this.port = port;
        this.props = props;
        this.jdbc = jdbc;
    }

    /** ¿Se puede autocompletar por DNI desde la página web pública? */
    public boolean publicAllowed() { return port.esProveedorPruebas() || props.publico(); }

    /**
     * Genera un DNI aleatorio de 8 dígitos que NO esté registrado como paciente ni como
     * personal, y devuelve sus datos (solo con el proveedor de pruebas: un DNI inventado
     * no corresponde a ninguna persona real).
     */
    public Map<String, Object> randomDni(String ip) {
        if (!port.esProveedorPruebas()) {
            throw AppException.conflict("La asignación de DNI aleatorios solo está disponible con el proveedor de pruebas");
        }
        for (int i = 0; i < 50; i++) {
            String dni = String.valueOf(40_000_000 + random.nextInt(39_999_999));
            Long used = jdbc.sql("""
                    SELECT (SELECT count(*) FROM "AHOMpaciente" WHERE dni = :d) + (SELECT count(*) FROM "AHOMcuenta" WHERE dni = :d)""")
                .param("d", dni).query(Long.class).single();
            if (used == 0) {
                Map<String, Object> out = lookup(dni, ip);
                out.put("random", true);
                return out;
            }
        }
        throw AppException.conflict("No se pudo generar un DNI libre, inténtalo de nuevo");
    }

    /** Qué ofrece la consulta de DNI (para mostrar u ocultar botones en las pantallas). */
    public Map<String, Object> info() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("test_provider", port.esProveedorPruebas());
        out.put("random", port.esProveedorPruebas());     // DNI aleatorio solo con datos ficticios
        out.put("public_lookup", publicAllowed());
        out.put("source", port.nombreFuente());
        return out;
    }

    /** Consulta desde la web pública: cuota propia y más baja por IP (protege la cuota del proveedor). */
    public Map<String, Object> publicLookup(String dni, String ip) {
        return lookup(dni, "web:" + ip, Math.max(1, Math.min(6, props.maxConsultasPorMinuto())));
    }

    public Map<String, Object> lookup(String dni, String ip) { return lookup(dni, ip, props.maxConsultasPorMinuto()); }

    private Map<String, Object> lookup(String dni, String ip, int limit) {
        if (dni == null || !dni.matches("^\\d{8}$")) {
            throw AppException.badRequest("El DNI debe tener exactamente 8 dígitos", "VALIDATION");
        }
        if (!permitir(ip, limit)) {
            throw new AppException(429, "TOO_MANY_REQUESTS", "Demasiadas consultas de DNI. Espere un minuto e intente de nuevo.");
        }
        IdentidadPersona p = port.consultarPorDni(dni).orElseThrow(() -> AppException.notFound(port.esProveedorPruebas()
                ? "DNI no encontrado en el proveedor de pruebas (use 10000001 a 10000005) o complete los datos manualmente"
                : "No se encontraron datos para el DNI ingresado. Complete los datos manualmente."));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dni", p.dni());
        out.put("full_name", p.nombreFormateado());
        out.put("nombres", p.nombres());
        out.put("apellido_paterno", p.apellidoPaterno());
        out.put("apellido_materno", p.apellidoMaterno());
        out.put("source", port.nombreFuente());
        out.put("test_provider", port.esProveedorPruebas());
        return out;
    }

    private boolean permitir(String ip, int limit) {
        long ahora = System.currentTimeMillis();
        Deque<Long> q = ventanas.computeIfAbsent(ip == null ? "?" : ip, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && ahora - q.peekFirst() > 60_000) q.pollFirst();
            if (q.size() >= limit) return false;
            q.addLast(ahora);
            return true;
        }
    }
}
