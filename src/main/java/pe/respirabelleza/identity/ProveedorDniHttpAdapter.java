package pe.respirabelleza.identity;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.config.ReniecProperties;

/**
 * PATRÓN ADAPTER — portado de EstéticaPlus.
 *
 * <p><b>Problema:</b> el proveedor autorizado de consulta de DNI expone su propia API HTTP
 * (JSON, códigos de error y autenticación propios). Si el servicio usara ese formato
 * directamente, cambiar de proveedor obligaría a reescribir la lógica de negocio.
 *
 * <p><b>Solución:</b> este adaptador implementa {@link ConsultaIdentidadPort}, llama al
 * proveedor con {@link RestClient} (con timeouts), traduce {@link RespuestaProveedorDni} →
 * {@link IdentidadPersona} y convierte los errores HTTP en errores del sistema.
 * La URL (con {@code {dni}}) y el token vienen de variables de entorno, nunca del código.
 */
public class ProveedorDniHttpAdapter implements ConsultaIdentidadPort {

    private static final Logger log = LoggerFactory.getLogger(ProveedorDniHttpAdapter.class);

    private final RestClient restClient;
    private final ReniecProperties props;

    public ProveedorDniHttpAdapter(ReniecProperties props) {
        if (props.urlTemplate() == null || !props.urlTemplate().startsWith("https://") || !props.urlTemplate().contains("{dni}")) {
            throw new IllegalStateException("reniec.proveedor=http requiere RENIEC_API_URL https con el marcador {dni}");
        }
        if (props.token() == null || props.token().isBlank()) {
            throw new IllegalStateException("reniec.proveedor=http requiere la variable de entorno RENIEC_API_TOKEN");
        }
        this.props = props;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(props.connectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(props.readTimeoutMs()));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public Optional<IdentidadPersona> consultarPorDni(String dni) {
        RespuestaProveedorDni r;
        try {
            r = restClient.get()
                .uri(props.urlTemplate(), Map.of("dni", dni))
                .accept(MediaType.APPLICATION_JSON)
                .headers(h -> h.setBearerAuth(props.token()))
                .retrieve()
                .body(RespuestaProveedorDni.class);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (HttpClientErrorException e) {
            int code = e.getStatusCode().value();
            if (code == 401 || code == 403) {
                log.error("El proveedor de DNI rechazó las credenciales (HTTP {})", code);
                throw new AppException(503, "IDENTITY_UNAVAILABLE", "El servicio de consulta de DNI no está disponible en este momento");
            }
            if (code == 429) {
                throw new AppException(429, "IDENTITY_QUOTA", "Se alcanzó el límite de consultas del proveedor. Intente más tarde.");
            }
            if (code == 400 || code == 422) return Optional.empty();
            throw new AppException(502, "IDENTITY_ERROR", "El proveedor de DNI devolvió un error");
        } catch (HttpServerErrorException e) {
            log.warn("Proveedor de DNI con error del servidor: HTTP {}", e.getStatusCode().value());
            throw new AppException(503, "IDENTITY_UNAVAILABLE", "El servicio de consulta de DNI no está disponible en este momento");
        } catch (ResourceAccessException e) {
            log.warn("Proveedor de DNI sin respuesta: {}", e.getMessage());
            throw new AppException(504, "IDENTITY_TIMEOUT", "El servicio de DNI no respondió a tiempo. Complete los datos manualmente.");
        } catch (RestClientException e) {
            log.warn("Respuesta del proveedor de DNI no interpretable: {}", e.getMessage());
            throw new AppException(502, "IDENTITY_ERROR", "Respuesta inválida del proveedor de DNI");
        }
        return Optional.of(adaptar(dni, r));
    }

    private IdentidadPersona adaptar(String dni, RespuestaProveedorDni r) {
        if (r == null || vacio(r.nombres()) || vacio(r.apellidoPaterno())) {
            throw new AppException(502, "IDENTITY_ERROR", "Respuesta incompleta del proveedor de DNI");
        }
        if (!vacio(r.documento()) && !dni.equals(r.documento().trim())) {
            throw new AppException(502, "IDENTITY_ERROR", "El proveedor devolvió un DNI distinto al consultado");
        }
        return new IdentidadPersona(dni, r.nombres().trim(), r.apellidoPaterno().trim(),
                vacio(r.apellidoMaterno()) ? "" : r.apellidoMaterno().trim());
    }

    private static boolean vacio(String s) { return s == null || s.isBlank(); }

    @Override
    public String nombreFuente() { return props.nombreProveedor() + " (proveedor externo autorizado; no es una consulta directa a RENIEC)"; }

    @Override
    public boolean esProveedorPruebas() { return false; }
}
