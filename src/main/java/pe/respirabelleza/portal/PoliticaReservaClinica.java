package pe.respirabelleza.portal;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import pe.respirabelleza.common.AppException;

/**
 * Estrategia concreta: horario regular de Respira Belleza.
 * Lunes a sábado de 9:00 a 19:00, turnos cada 30 minutos, reservas con al menos 1 hora
 * de anticipación y hasta 60 días a futuro, máximo 3 citas activas por paciente y
 * cancelación en línea hasta 2 horas antes.
 */
@Component
public class PoliticaReservaClinica implements PoliticaReserva {

    static final LocalTime APERTURA = LocalTime.of(9, 0);
    static final LocalTime CIERRE = LocalTime.of(19, 0);
    static final int PASO_MIN = 30;
    static final int ANTICIPACION_MIN = 60;
    static final int DIAS_MAXIMOS = 60;
    static final int MAX_ACTIVAS = 3;
    static final int HORAS_CANCELACION = 2;

    @Override
    public List<LocalTime> horariosDelDia(LocalDate dia, int duracionMin) {
        List<LocalTime> out = new ArrayList<>();
        if (dia.getDayOfWeek() == DayOfWeek.SUNDAY) return out;
        for (LocalTime t = APERTURA; !t.plusMinutes(duracionMin).isAfter(CIERRE); t = t.plusMinutes(PASO_MIN)) {
            out.add(t);
            if (t.plusMinutes(PASO_MIN).isBefore(t)) break;   // protección ante desbordes de medianoche
        }
        return out;
    }

    @Override
    public void validarReserva(LocalDateTime inicio, int duracionMin, LocalDateTime ahora, long reservasActivas) {
        if (!horariosDelDia(inicio.toLocalDate(), duracionMin).contains(inicio.toLocalTime())) {
            throw AppException.badRequest("Elige uno de los horarios disponibles (lunes a sábado, 9:00 a 19:00)");
        }
        if (inicio.isBefore(ahora.plusMinutes(ANTICIPACION_MIN))) {
            throw AppException.badRequest("Las reservas en línea se hacen con al menos 1 hora de anticipación");
        }
        if (inicio.toLocalDate().isAfter(ahora.toLocalDate().plusDays(DIAS_MAXIMOS))) {
            throw AppException.badRequest("Solo se puede reservar hasta " + DIAS_MAXIMOS + " días a futuro");
        }
        if (reservasActivas >= MAX_ACTIVAS) {
            throw AppException.conflict("Ya tienes " + MAX_ACTIVAS + " citas pendientes. Cancela una o llama a la clínica.");
        }
    }

    @Override
    public boolean puedeCancelar(LocalDateTime inicio, LocalDateTime ahora) {
        return inicio.isAfter(ahora.plusHours(HORAS_CANCELACION));
    }

    @Override
    public String descripcion() {
        return "Lunes a sábado de 9:00 a 19:00 · reserva con 1 hora de anticipación y hasta " + DIAS_MAXIMOS
                + " días antes · máximo " + MAX_ACTIVAS + " citas pendientes · cancelación en línea hasta "
                + HORAS_CANCELACION + " horas antes";
    }
}
