package pe.respirabelleza.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import pe.respirabelleza.config.ReniecProperties;

/** Elige el adaptador de consulta de DNI según {@code reniec.proveedor} (pruebas | http). */
@Configuration
public class IdentityConfig {

    private static final Logger log = LoggerFactory.getLogger(IdentityConfig.class);

    @Bean
    public ConsultaIdentidadPort consultaIdentidadPort(ReniecProperties props) {
        if ("http".equalsIgnoreCase(props.proveedor())) {
            log.info("Consulta de DNI: proveedor externo '{}'", props.nombreProveedor());
            return new ProveedorDniHttpAdapter(props);
        }
        log.info("Consulta de DNI: PROVEEDOR DE PRUEBAS (datos ficticios). Configure RENIEC_PROVEEDOR=http para uno real.");
        return new ProveedorDniPruebasAdapter();
    }
}
