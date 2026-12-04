package pe.respirabelleza.attendance;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.ClinicClock;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.security.AuthUser;
import pe.respirabelleza.user.UserRepository;

/**
 * Control de horario: marcaciones y cálculo automático de horas extra.
 *
 * <p>Horas extra por día: {@code max(0, horas_del_día − jornada_pactada)}.
 * Si alguien marca varias veces el mismo día (p. ej. sale a almorzar), cada
 * jornada aporta solo la parte que excede la jornada ya acumulada.
 */
@Service
public class AttendanceService {

    private final AttendanceRepository repo;
    private final UserRepository users;
    private final ClinicClock clock;
    private final DomainEvents events;

    public AttendanceService(AttendanceRepository repo, UserRepository users, ClinicClock clock, DomainEvents events) {
        this.repo = repo;
        this.users = users;
        this.clock = clock;
        this.events = events;
    }

    public Map<String, Object> status(long userId) {
        Map<String, Object> out = new HashMap<>();
        out.put("open", repo.findOpen(userId));
        out.put("today", clock.today().toString());
        return out;
    }

    public Map<String, Object> checkIn(AuthUser me, String notes) {
        if (repo.findOpen(me.id()) != null) throw AppException.conflict("Ya registraste tu ingreso. Marca primero tu salida.");
        String n = notes == null ? null : notes.substring(0, Math.min(200, notes.length()));
        long id = repo.checkIn(me.id(), clock.today(), clock.now(), n);
        events.publish("attendance.check_in", me.id(), "AHOMasistencia", id);
        return repo.findById(id);
    }

    @Transactional
    public Map<String, Object> checkOut(AuthUser me) {
        Map<String, Object> open = repo.findOpen(me.id());
        if (open == null) throw AppException.conflict("No tienes un ingreso abierto.");
        Map<String, Object> row = close(open, parse(Rows.str(open, "check_in")), clock.now());
        events.publish("attendance.check_out", me.id(), "AHOMasistencia", Rows.id(open, "id"),
                Map.of("worked", row.get("worked_hours"), "overtime", row.get("overtime_hours")));
        return row;
    }

    /** Cierra una jornada calculando horas trabajadas y horas extra. */
    private Map<String, Object> close(Map<String, Object> session, OffsetDateTime in, OffsetDateTime out) {
        long id = Rows.id(session, "id");
        long userId = Rows.id(session, "user_id");
        double shift = Rows.dbl(users.findPublicById(userId), "shift_hours");
        double worked = Math.max(0, ClinicClock.hoursBetween(in, out));
        double prev = repo.workedOnDate(userId, LocalDate.parse(Rows.str(session, "work_date")), id);
        double overtime = Math.max(0, prev + worked - shift) - Math.max(0, prev - shift);
        repo.close(id, in, out, round2(worked), round2(overtime));
        return repo.findById(id);
    }

    /**
     * Corrección administrativa (olvidó marcar, error de hora). Queda registrado
     * quién la hizo en {@code edited_by} y en la auditoría.
     */
    @Transactional
    public Map<String, Object> correct(long id, Body b, AuthUser actor) {
        Map<String, Object> row = repo.findById(id);
        if (row == null) throw AppException.notFound("Marcación no encontrada");
        OffsetDateTime in = b.has("check_in") ? parse(b.str("check_in")) : parse(Rows.str(row, "check_in"));
        OffsetDateTime out = b.has("check_out") ? parse(b.str("check_out"))
                : row.get("check_out") == null ? null : parse(Rows.str(row, "check_out"));
        if (out != null && !out.isAfter(in)) throw AppException.badRequest("La salida debe ser posterior al ingreso");
        String notes = b.present("notes") ? b.str("notes", 200) : Rows.str(row, "notes");

        Map<String, Object> result;
        if (out == null) {
            repo.correctOpen(id, in, notes, actor.id());
            result = repo.findById(id);
        } else {
            repo.markEdited(id, notes, actor.id());
            result = close(row, in, out);
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("check_in", in.toString());
        details.put("check_out", out == null ? null : out.toString());
        events.publish("attendance.corrected", actor.id(), "AHOMasistencia", id, details);
        return result;
    }

    public List<Map<String, Object>> list(Long userId, String from, String to) {
        return repo.list(userId, date(from), date(to));
    }

    /** Reporte de horas extra (por defecto: mes en curso). */
    public Map<String, Object> overtimeReport(String from, String to) {
        LocalDate today = clock.today();
        LocalDate f = date(from) == null ? today.withDayOfMonth(1) : date(from);
        LocalDate t = date(to) == null ? today : date(to);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", f.toString());
        out.put("to", t.toString());
        out.put("rows", repo.overtimeReport(f, t));
        return out;
    }

    /* ── utilidades ── */
    private static double round2(double v) { return Math.round(v * 100) / 100.0; }

    private static LocalDate date(String s) {
        try {
            return s == null || s.isBlank() ? null : LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static OffsetDateTime parse(String iso) {
        try {
            return OffsetDateTime.ofInstant(Instant.parse(iso), ZoneOffset.UTC);
        } catch (DateTimeParseException | NullPointerException e) {
            throw AppException.badRequest("Fecha/hora inválida");
        }
    }
}
