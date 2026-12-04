package pe.respirabelleza.appointment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.clinical.ClinicalRepository;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.security.AuthUser;
import pe.respirabelleza.user.UserRepository;

/**
 * Agenda: crear, reprogramar, cambiar estado y quitar citas.
 *
 * <p>Reglas: un médico no puede tener dos citas activas que se crucen (se
 * valida aquí y, como segunda barrera, con una restricción de exclusión en
 * PostgreSQL). El médico solo ve y gestiona su propia agenda.
 */
@Service
public class AppointmentService {

    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final Set<String> STATUSES = Set.of("programada", "confirmada", "atendida", "cancelada", "no_asistio");
    private static final Set<String> CLOSED = Set.of("atendida", "cancelada");

    private final AppointmentRepository repo;
    private final ClinicalRepository patients;
    private final UserRepository users;
    private final DomainEvents events;
    private final pe.respirabelleza.notification.NotificationService notifier;

    public AppointmentService(AppointmentRepository repo, ClinicalRepository patients, UserRepository users,
                              DomainEvents events, pe.respirabelleza.notification.NotificationService notifier) {
        this.notifier = notifier;
        this.repo = repo;
        this.patients = patients;
        this.users = users;
        this.events = events;
    }

    public List<Map<String, Object>> list(String from, String to, Long doctorId, String status, AuthUser me) {
        Long doctor = me.isDoctor() ? Long.valueOf(me.id()) : doctorId;   // mínimo privilegio
        return repo.list(date(from), date(to), doctor, status);
    }

    /** Validaciones comunes a crear y reprogramar. */
    private void validateSlot(long doctorId, LocalDateTime start, LocalDateTime end, long excludeId) {
        if (!end.isAfter(start)) throw AppException.badRequest("La hora de fin debe ser posterior al inicio");
        if (!start.toLocalDate().equals(end.toLocalDate()) && !(end.toLocalTime().equals(java.time.LocalTime.MIDNIGHT)
                && end.toLocalDate().equals(start.toLocalDate().plusDays(1)))) {
            throw AppException.badRequest("La cita debe empezar y terminar el mismo día");
        }
        Map<String, Object> doctor = users.findPublicById(doctorId);
        if (doctor == null || !"medico".equals(doctor.get("role")) || !Rows.bool(doctor, "active")) {
            throw AppException.badRequest("Médico no válido");
        }
        if (repo.overlaps(doctorId, start, end, excludeId)) throw AppException.conflict("El médico ya tiene una cita en ese horario");
    }

    @Transactional
    public Map<String, Object> create(Body b, AuthUser actor) {
        b.require("patient_id", "doctor_id", "service", "start_at", "end_at");
        long patientId = b.id("patient_id");
        long doctorId = b.id("doctor_id");
        if (patients.findPatient(patientId) == null) throw AppException.badRequest("Paciente no válido");
        LocalDateTime start = stamp(b.str("start_at"));
        LocalDateTime end = stamp(b.str("end_at"));
        validateSlot(doctorId, start, end, 0);
        long id = repo.insert(patientId, doctorId, b.str("service", 120), start, end, b.str("notes", 500), actor.id());
        events.publish("appointment.created", actor.id(), "AHOMcita", id);
        notifier.appointmentConfirmed(id);          // confirmación al paciente por correo
        return repo.findById(id);
    }

    /** Reprogramar: horario, médico, servicio o notas. */
    @Transactional
    public Map<String, Object> reschedule(long id, Body b, AuthUser actor) {
        Map<String, Object> appt = existing(id);
        if (CLOSED.contains(Rows.str(appt, "status"))) throw AppException.badRequest("No se puede modificar una cita cerrada");
        long doctorId = b.has("doctor_id") ? b.id("doctor_id") : Rows.id(appt, "doctor_id");
        LocalDateTime start = stamp(b.has("start_at") ? b.str("start_at") : Rows.str(appt, "start_at"));
        LocalDateTime end = stamp(b.has("end_at") ? b.str("end_at") : Rows.str(appt, "end_at"));
        validateSlot(doctorId, start, end, id);

        Map<String, Object> ch = new HashMap<>();
        ch.put("doctor_id", doctorId);
        ch.put("start_at", start);
        ch.put("end_at", end);
        if (b.has("service")) ch.put("service", b.str("service", 120));
        if (b.present("notes")) ch.put("notes", b.str("notes", 500));
        repo.update(id, ch);
        events.publish("appointment.rescheduled", actor.id(), "AHOMcita", id,
                Map.of("from", Rows.str(appt, "start_at"), "to", start.format(LOCAL)));
        return repo.findById(id);
    }

    public Map<String, Object> setStatus(long id, String status, AuthUser actor) {
        if (status == null || !STATUSES.contains(status)) throw AppException.badRequest("Estado no válido");
        Map<String, Object> appt = existing(id);
        if (actor.isDoctor() && Rows.id(appt, "doctor_id") != actor.id()) throw AppException.forbidden("La cita no es de tu agenda");
        repo.update(id, Map.of("status", status));
        events.publish("appointment.status", actor.id(), "AHOMcita", id, Map.of("status", status));
        if ("cancelada".equals(status) && !"cancelada".equals(Rows.str(appt, "status"))) notifier.appointmentCancelled(id);
        return repo.findById(id);
    }

    /** Quitar cita (definitivo). Una cita atendida no se elimina: es parte del historial. */
    public void remove(long id, AuthUser actor) {
        Map<String, Object> appt = existing(id);
        if ("atendida".equals(appt.get("status"))) {
            throw AppException.badRequest("Una cita atendida no se elimina; forma parte del historial");
        }
        repo.delete(id);
        events.publish("appointment.deleted", actor.id(), "AHOMcita", id);
    }

    private Map<String, Object> existing(long id) {
        Map<String, Object> a = repo.findById(id);
        if (a == null) throw AppException.notFound("Cita no encontrada");
        return a;
    }

    private static LocalDateTime stamp(String s) {
        try {
            return LocalDateTime.parse(s, LOCAL);
        } catch (DateTimeParseException | NullPointerException e) {
            throw AppException.badRequest("Formato de fecha/hora inválido (AAAA-MM-DDTHH:MM)");
        }
    }

    private static LocalDate date(String s) {
        try {
            return s == null || s.isBlank() ? null : LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Fecha inválida (AAAA-MM-DD)");
        }
    }
}
