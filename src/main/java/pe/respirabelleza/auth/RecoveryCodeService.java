package pe.respirabelleza.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;

/**
 * Códigos de recuperación de 6 dígitos enviados por correo.
 *
 * <ul>
 *   <li>Se generan con {@link SecureRandom}; en la base solo se guarda su hash SHA-256.</li>
 *   <li>Vencen en {@code app.reset-token-minutes} (15 min), sirven una sola vez y admiten
 *       como máximo {@link #MAX_INTENTOS} intentos: así no se pueden adivinar.</li>
 *   <li>Solo hay un código vigente por cuenta y no se reenvía más de uno por minuto.</li>
 *   <li>El correo se envía en segundo plano para que el inicio de sesión responda al instante.</li>
 * </ul>
 */
@Service
public class RecoveryCodeService {

    private static final Logger log = LoggerFactory.getLogger(RecoveryCodeService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    public static final int MAX_INTENTOS = 5;
    private static final int SEGUNDOS_ENTRE_ENVIOS = 60;
    private static final int MAX_POR_HORA = 5;

    private final JdbcClient jdbc;
    private final MailService mail;
    private final AppProperties props;
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "correo-recuperacion");
        t.setDaemon(true);
        return t;
    });

    public RecoveryCodeService(JdbcClient jdbc, MailService mail, AppProperties props) {
        this.jdbc = jdbc;
        this.mail = mail;
        this.props = props;
    }

    /** Resultado de emitir un código: a qué correo (enmascarado) y si realmente se envió uno nuevo. */
    public record Envio(String correo, boolean nuevo, int minutos) {
        public Map<String, Object> asMap() {
            return Map.of("codeSentTo", correo, "codeMinutes", minutos, "newCode", nuevo);
        }
    }

    /**
     * Genera y envía un código. Si ya se envió uno hace menos de un minuto, no envía otro
     * (evita llenar el correo) y responde con el mismo destino.
     */
    public Envio issue(String tipo, long cuentaId, String email, String nombre, boolean porBloqueo) {
        int minutos = props.resetTokenMinutes();
        Long reciente = jdbc.sql("""
                SELECT count(*) FROM "AHOMcodigo_recuperacion"
                WHERE tipo = :t AND cuenta_id = :c AND NOT used AND created_at > now() - make_interval(secs => :s)""")
            .param("t", tipo).param("c", cuentaId).param("s", SEGUNDOS_ENTRE_ENVIOS).query(Long.class).single();
        Long ultimaHora = jdbc.sql("""
                SELECT count(*) FROM "AHOMcodigo_recuperacion"
                WHERE tipo = :t AND cuenta_id = :c AND created_at > now() - interval '1 hour'""")
            .param("t", tipo).param("c", cuentaId).query(Long.class).single();
        // Máx. 1 código por minuto y 5 por hora por cuenta: nadie puede llenar el correo de otra persona.
        if (reciente > 0 || ultimaHora >= MAX_POR_HORA) return new Envio(mask(email), false, minutos);

        jdbc.sql("UPDATE \"AHOMcodigo_recuperacion\" SET used = TRUE WHERE tipo = :t AND cuenta_id = :c AND NOT used")
            .param("t", tipo).param("c", cuentaId).update();
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        jdbc.sql("""
                INSERT INTO "AHOMcodigo_recuperacion" (tipo, cuenta_id, code_hash, motivo, expires_at)
                VALUES (:t, :c, :h, :m, :e)""")
            .param("t", tipo).param("c", cuentaId).param("h", hash(tipo, cuentaId, code))
            .param("m", porBloqueo ? "bloqueo" : "solicitud").param("e", OffsetDateTime.now().plusMinutes(minutos))
            .update();
        sender.submit(() -> {
            try { mail.sendRecoveryCode(email, nombre, code, minutos, porBloqueo, props.maxLoginAttempts()); }
            catch (Exception e) { log.error("No se pudo enviar el código de recuperación a {}", mask(email), e); }
        });
        return new Envio(mask(email), true, minutos);
    }

    /**
     * Verifica el código y lo consume. Lanza un error claro si no es válido, venció
     * o se agotaron los intentos.
     */
    public void verify(String tipo, long cuentaId, String code) {
        String c = code == null ? "" : code.replaceAll("\\s", "");
        Map<String, Object> row = jdbc.sql("""
                SELECT id, code_hash, attempts, expires_at > now() AS vigente FROM "AHOMcodigo_recuperacion"
                WHERE tipo = :t AND cuenta_id = :c AND NOT used ORDER BY created_at DESC LIMIT 1""")
            .param("t", tipo).param("c", cuentaId).query(Rows.MAPPER).optional().orElse(null);
        if (row == null || !Rows.bool(row, "vigente")) {
            throw AppException.badRequest("El código no es válido o ya venció. Solicita uno nuevo.", "CODE_EXPIRED");
        }
        long id = Rows.id(row, "id");
        boolean ok = c.matches("^\\d{6}$") && MessageDigest.isEqual(
                hash(tipo, cuentaId, c).getBytes(StandardCharsets.US_ASCII),
                Rows.str(row, "code_hash").getBytes(StandardCharsets.US_ASCII));
        if (ok) {
            int n = jdbc.sql("UPDATE \"AHOMcodigo_recuperacion\" SET used = TRUE WHERE id = :id AND NOT used").param("id", id).update();
            if (n == 1) return;                               // consumo atómico: no se usa dos veces en paralelo
            throw AppException.badRequest("El código ya fue usado. Solicita uno nuevo.", "CODE_EXPIRED");
        }
        int intentos = ((Number) row.get("attempts")).intValue() + 1;
        boolean agotado = intentos >= MAX_INTENTOS;
        jdbc.sql("UPDATE \"AHOMcodigo_recuperacion\" SET attempts = :a, used = :u WHERE id = :id")
            .param("a", intentos).param("u", agotado).param("id", id).update();
        if (agotado) {
            throw AppException.badRequest("Ingresaste " + MAX_INTENTOS + " códigos incorrectos. Por seguridad ese código se anuló: solicita uno nuevo.", "CODE_EXPIRED");
        }
        throw new AppException(400, "CODE_INVALID", "Código incorrecto. Te quedan " + (MAX_INTENTOS - intentos) + " intento(s).",
                Map.of("field", "code", "remainingAttempts", MAX_INTENTOS - intentos));
    }

    private static String hash(String tipo, long cuentaId, String code) {
        return TokenHash.sha256(tipo + ":" + cuentaId + ":" + code);
    }

    /** "lucia.mendoza@gmail.com" → "l**********a@gmail.com" */
    public static String mask(String email) {
        if (email == null || !email.contains("@")) return "tu correo registrado";
        String[] p = email.split("@", 2);
        String u = p[0];
        String m = u.length() <= 2 ? u.charAt(0) + "*" : u.charAt(0) + "*".repeat(Math.min(10, u.length() - 2)) + u.charAt(u.length() - 1);
        return m + "@" + p[1];
    }
}
