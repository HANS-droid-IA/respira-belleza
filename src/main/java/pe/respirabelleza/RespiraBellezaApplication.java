package pe.respirabelleza;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Punto de entrada del sistema Respira Belleza.
 *
 * <p>Arquitectura en capas, organizada por funcionalidad (package-by-feature):
 * <pre>
 *   web (Controller) → service (reglas de negocio) → repository (SQL) → PostgreSQL
 * </pre>
 * Cada paquete agrupa todo lo de un módulo: {@code auth}, {@code user},
 * {@code attendance}, {@code clinical}, {@code appointment}, {@code inventory},
 * {@code dashboard}, {@code audit}. Lo transversal vive en {@code config},
 * {@code security} y {@code common}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class RespiraBellezaApplication {

    public static void main(String[] args) {
        SpringApplication.run(RespiraBellezaApplication.class, args);
    }
}
