package pe.respirabelleza.security;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.config.AppProperties;

/**
 * Emisión y verificación de tokens de sesión JWT firmados con HMAC-SHA256
 * (librería Nimbus incluida en Spring Security). El token solo lleva el id y
 * el rol; los permisos se revalidan contra la base de datos en cada petición.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String ISSUER = "respira-belleza";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final Duration ttl;

    public JwtService(AppProperties props) {
        byte[] secret;
        if (props.jwtSecret() == null || props.jwtSecret().isBlank()) {
            secret = new byte[48];
            new SecureRandom().nextBytes(secret);
            log.warn("app.jwt-secret no está configurado: se generó uno temporal "
                    + "(las sesiones se cerrarán al reiniciar). Configúralo en producción.");
        } else {
            secret = props.jwtSecret().getBytes(StandardCharsets.UTF_8);
            if (secret.length < 32) {
                throw new IllegalStateException("app.jwt-secret debe tener al menos 32 caracteres");
            }
        }
        SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.ttl = props.jwtExpiration() == null ? Duration.ofHours(8) : props.jwtExpiration();
    }

    /** Crea un token para el usuario. */
    public String issue(long userId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim("role", role)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /**
     * Verifica firma y expiración.
     *
     * @return id del usuario
     * @throws AppException 401 TOKEN_INVALID si el token no es válido
     */
    /**
     * Token de la página web para un paciente. Lleva {@code typ=portal}: el filtro JWT
     * lo acepta SOLO en /api/portal/** y nunca lo confunde con una cuenta del personal.
     */
    public String issuePortal(long patientId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(Long.toString(patientId))
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim("role", "cliente")
                .claim("typ", PORTAL)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /**
     * Enlace firmado de UN archivo, válido 2 minutos. Permite abrir un PDF o una imagen en una
     * pestaña nueva (que no puede enviar la cabecera Authorization) sin exponer el token de sesión.
     *
     * @param resource p. ej. "doc:12" o "record:40"
     */
    public String issueFileLink(String resource, boolean download) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER).subject(resource).issuedAt(now).expiresAt(now.plusSeconds(120))
                .claim("typ", "file").claim("dl", download).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    /** Enlace de archivo validado. */
    public record FileLink(String resource, boolean download) { }

    public FileLink verifyFileLink(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            if (!"file".equals(jwt.getClaimAsString("typ"))) throw new JwtException("tipo");
            return new FileLink(jwt.getSubject(), Boolean.TRUE.equals(jwt.getClaimAsBoolean("dl")));
        } catch (JwtException e) {
            throw new AppException(401, "LINK_EXPIRED", "El enlace del archivo venció. Vuelve a abrirlo desde el sistema.");
        }
    }

    /** Tipo de token: personal (intranet) o paciente (página web). */
    public static final String PORTAL = "portal";

    /** Resultado de validar un token. */
    public record TokenInfo(long id, boolean portal) { }

    /** Compatibilidad: id del usuario de la intranet. */
    public long verify(String token) { return verifyToken(token).id(); }

    public TokenInfo verifyToken(String token) {
        try {
            Jwt jwt = decoder.decode(token);   // valida firma HS256 y fecha de expiración
            if ("file".equals(jwt.getClaimAsString("typ"))) throw new JwtException("enlace de archivo");
            return new TokenInfo(Long.parseLong(jwt.getSubject()), PORTAL.equals(jwt.getClaimAsString("typ")));
        } catch (JwtException | NumberFormatException e) {
            throw AppException.unauthorized("Sesión expirada o inválida. Inicia sesión nuevamente.", "TOKEN_INVALID");
        }
    }
}
