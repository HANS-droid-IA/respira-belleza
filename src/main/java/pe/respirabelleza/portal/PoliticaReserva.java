package pe.respirabelleza.portal;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * PATRÓN STRATEGY — política de reservas en línea.
 *
 * <p><b>Problema:</b> las reglas para reservar desde la web (horario de atención, anticipación
 * mínima, días a futuro, máximo de citas por paciente, plazo para cancelar) cambian según la
 * clínica o la temporada. Si estuvieran escritas dentro del servicio, cada cambio obligaría a
 * tocar la lógica de reservas.
 *
 * <p><b>Solución:</b> el servicio del portal depende de esta interfaz; la implementación concreta
 * ({@link PoliticaReservaClinica}) encapsula las reglas y se puede reemplazar por otra
 * (p. ej. horario de verano o campaña) sin modificar {@link PortalService}.
 */
public interface PoliticaReserva {

    /** Horas de inicio posibles de un día para una duración dada (vacío si no se atiende). */
    List<LocalTime> horariosDelDia(LocalDate dia, int duracionMin);

    /** Valida una reserva concreta; lanza AppException con el motivo si no cumple. */
    void validarReserva(LocalDateTime inicio, int duracionMin, LocalDateTime ahora, long reservasActivas);

    /** ¿Se puede cancelar en línea una cita que empieza a esta hora? */
    boolean puedeCancelar(LocalDateTime inicio, LocalDateTime ahora);

    /** Texto de las reglas, para mostrarlo en la web. */
    String descripcion();
}
