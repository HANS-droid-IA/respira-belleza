package pe.respirabelleza.common;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.stereotype.Component;

import pe.respirabelleza.config.AppProperties;

/**
 * Reloj de la clínica: centraliza la zona horaria para que "hoy" signifique
 * lo mismo en todo el sistema, sin importar dónde corra el servidor.
 */
@Component
public class ClinicClock {

    private final AppProperties props;

    public ClinicClock(AppProperties props) { this.props = props; }

    /** Fecha local de la clínica. */
    public LocalDate today() { return LocalDate.now(props.zone()); }

    /** Instante actual en UTC (para columnas TIMESTAMPTZ). */
    public OffsetDateTime now() { return OffsetDateTime.now(ZoneOffset.UTC); }

    /** Horas entre dos instantes, redondeadas a 2 decimales. */
    public static double hoursBetween(OffsetDateTime a, OffsetDateTime b) {
        return Math.round((java.time.Duration.between(a, b).toSeconds() / 3600.0) * 100) / 100.0;
    }
}
