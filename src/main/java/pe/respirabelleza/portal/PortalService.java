package pe.respirabelleza.portal;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;
import pe.respirabelleza.security.JwtService;

/**
 * Portal de pacientes de la página web (equivale al rol CLIENTE de EstéticaPlus):
 * registro, inicio de sesión con bloqueo al 4.º intento fallido, reserva y cancelación de citas.
 * Las reglas de reserva se delegan en {@link PoliticaReserva} (Strategy).
 */
@Service
public class PortalService {

    private static final int MINUTOS_BLOQUEO = 15;
    /** Hash ficticio: se verifica aunque el correo no exista (evita adivinar correos por el tiempo de respuesta). */
    private final String hashFalso;

    private final PortalRepository repo;
    private final PoliticaReserva politica;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final DomainEvents events;
    private final AppProperties props;
    private final pe.respirabelleza.clinical.ClinicalRepository clinical;
    private final pe.respirabelleza.notification.NotificationService notifier;
    private final pe.respirabelleza.auth.RecoveryCodeService codes;

    public PortalService(PortalRepository repo, PoliticaReserva politica, PasswordEncoder encoder, JwtService jwt,
                         DomainEvents events, AppProperties props, pe.respirabelleza.clinical.ClinicalRepository clinical,
                         pe.respirabelleza.notification.NotificationService notifier,
                         pe.respirabelleza.auth.RecoveryCodeService codes) {
        this.codes = codes;
        this.clinical = clinical;
        this.notifier = notifier;
        this.repo = repo;
        this.politica = politica;
        this.encoder = encoder;
        this.jwt = jwt;
        this.events = events;
        this.props = props;
        this.hashFalso = encoder.encode("respira-belleza-cuenta-inexistente");
    }

    /* ─────────────── Cuenta ─────────────── */

    /**
     * Crea la cuenta web. Si el DNI ya es paciente de la clínica, solo se vincula cuando el correo
     * coincide con el registrado en recepción: así nadie puede "adueñarse" de la ficha de otra persona.
     */
    @Transactional
    public Map<String, Object> register(Body b) {
        b.require("dni", "full_name", "email", "password");
        String dni = b.str("dni", 15);
        String email = b.str("email", 120).toLowerCase();
        if (!dni.matches("^[0-9A-Za-z]{8,15}$")) throw AppException.badRequest("Documento inválido (DNI de 8 dígitos o CE)", "VALIDATION");
        if (!Body.EMAIL.matcher(email).matches()) throw AppException.badRequest("Correo inválido", "VALIDATION");
        Body.assertStrongPassword(b.raw("password"));
        if (repo.accountByEmail(email) != null) {
            throw new AppException(409, "DUPLICATE_EMAIL", "Ya existe una cuenta con ese correo. Inicia sesión.", Map.of("field", "email"));
        }

        Map<String, Object> patient = repo.patientByDni(dni);
        long patientId;
        if (patient != null) {
            patientId = Rows.id(patient, "id");
            if (repo.accountExistsForPatient(patientId)) {
                throw new AppException(409, "DUPLICATE_DNI", "Ese documento ya tiene una cuenta web. Inicia sesión.", Map.of("field", "dni"));
            }
            String registered = Rows.str(patient, "email");
            if (registered == null || !registered.equalsIgnoreCase(email)) {
                throw AppException.conflict("Ya eres paciente de la clínica. Para proteger tu historial, usa el correo que "
                        + "registraste en recepción o pide que lo actualicen.");
            }
        } else {
            // perfil nuevo: el correo y el celular no deben pertenecer a otro paciente
            if (clinical.findDuplicate("email", email, null) != null) {
                throw new AppException(409, "DUPLICATE_EMAIL", "Ese correo ya está registrado para otro paciente. "
                        + "Usa otro correo o acércate a recepción.", Map.of("field", "email"));
            }
            String phone = b.str("phone", 20);
            if (phone != null && phone.replaceAll("\\D", "").length() >= 7 && clinical.findDuplicate("phone", phone, null) != null) {
                throw new AppException(409, "DUPLICATE_PHONE", "Ese celular ya está registrado para otro paciente.", Map.of("field", "phone"));
            }
            patientId = repo.insertPatient(dni, b.str("full_name", 120), date(b.str("birth_date")), b.str("phone", 20), email);
        }
        try {
            repo.insertAccount(patientId, email, encoder.encode(b.raw("password")));
        } catch (DataIntegrityViolationException e) {
            throw AppException.conflict("Ya existe una cuenta con esos datos. Inicia sesión.");
        }
        events.publish("portal.register", null, "AHOMpaciente", patientId, Map.of("origen", "web"));
        notifier.welcomePatient(patientId);                     // bienvenida por correo
        Map<String, Object> out = session(patientId);
        out.put("welcome", true);
        out.put("notified", notifier.channelsFor(patientId));
        return out;
    }

    /** Inicio de sesión del paciente: al 4.º intento fallido (app.max-login-attempts) la cuenta se bloquea 15 minutos. */
    @Transactional(noRollbackFor = AppException.class)
    public Map<String, Object> login(Body b) {
        b.require("email", "password");
        Map<String, Object> acc = repo.accountByEmail(b.str("email", 120));
        if (acc == null) {
            encoder.matches(b.raw("password"), hashFalso);
            throw AppException.unauthorized("Correo o contraseña incorrectos", "BAD_CREDENTIALS");
        }
        final int MAX_INTENTOS = props.maxLoginAttempts();
        long id = Rows.id(acc, "id");
        String lockedUntil = Rows.str(acc, "locked_until");
        if (lockedUntil != null && OffsetDateTime.parse(lockedUntil).isAfter(OffsetDateTime.now())) {
            throw new AppException(423, "ACCOUNT_LOCKED", "Tu cuenta está bloqueada por " + MAX_INTENTOS
                    + " intentos fallidos. Ingresa el código que enviamos a tu correo para crear una nueva contraseña,"
                    + " o vuelve a intentarlo en " + MINUTOS_BLOQUEO + " minutos.",
                    Map.of("codeSentTo", pe.respirabelleza.auth.RecoveryCodeService.mask(Rows.str(acc, "email"))));
        }
        if (!encoder.matches(b.raw("password"), Rows.str(acc, "password_hash"))) {
            int attempts = (int) Rows.dbl(acc, "failed_attempts") + 1;
            boolean lock = attempts >= MAX_INTENTOS;
            repo.loginFailed(id, lock ? 0 : attempts, lock ? OffsetDateTime.now().plusMinutes(MINUTOS_BLOQUEO) : null);
            if (lock) {
                events.publish("portal.locked", null, "AHOMportal", id);
                // Requisito: al bloquearse llega un código de recuperación al correo del paciente.
                var envio = codes.issue("paciente", id, Rows.str(acc, "email"), patientName(acc), true);
                throw new AppException(423, "ACCOUNT_LOCKED", "Llegaste al intento " + MAX_INTENTOS
                        + " fallido y tu cuenta se bloqueó. Te enviamos un código de 6 dígitos a " + envio.correo()
                        + " para crear una nueva contraseña.", envio.asMap());
            }
            throw new AppException(401, "BAD_CREDENTIALS", "Correo o contraseña incorrectos. Te quedan "
                    + (MAX_INTENTOS - attempts) + " intento(s).", Map.of("remainingAttempts", MAX_INTENTOS - attempts));
        }
        repo.loginOk(id);
        return session(Rows.id(acc, "patient_id"));
    }

    private String patientName(Map<String, Object> acc) {
        Map<String, Object> p = repo.profile(Rows.id(acc, "patient_id"));
        return p == null ? "" : Rows.str(p, "full_name");
    }

    /** "¿Olvidaste tu contraseña?": envía un código si el correo tiene cuenta (la respuesta no lo revela). */
    @Transactional
    public Map<String, Object> requestCode(Body b) {
        b.require("email");
        Map<String, Object> acc = repo.accountByEmail(b.str("email", 120));
        if (acc != null) {
            codes.issue("paciente", Rows.id(acc, "id"), Rows.str(acc, "email"), patientName(acc), false);
            events.publish("portal.code_sent", null, "AHOMportal", Rows.id(acc, "id"));
        }
        return Map.of("message", "Si el correo tiene una cuenta, te enviamos un código de 6 dígitos. Vence en "
                + props.resetTokenMinutes() + " minutos.");
    }

    /** Nueva contraseña con el código del correo; también desbloquea la cuenta. */
    @Transactional(noRollbackFor = AppException.class)
    public Map<String, Object> resetWithCode(Body b) {
        b.require("email", "code", "password");
        Body.assertStrongPassword(b.raw("password"));
        Map<String, Object> acc = repo.accountByEmail(b.str("email", 120));
        if (acc == null) throw AppException.badRequest("El código no es válido o ya venció. Solicita uno nuevo.", "CODE_EXPIRED");
        long id = Rows.id(acc, "id");
        codes.verify("paciente", id, b.str("code"));
        repo.resetPassword(id, encoder.encode(b.raw("password")));
        events.publish("portal.password_reset", null, "AHOMportal", id);
        return Map.of("message", "Listo: tu contraseña se cambió y tu cuenta está desbloqueada. Ya puedes ingresar.");
    }

    public Map<String, Object> me(long patientId) {
        Map<String, Object> p = repo.profile(patientId);
        if (p == null) throw AppException.unauthorized("Tu cuenta no está disponible", "ACCOUNT_UNAVAILABLE");
        p.put("policy", politica.descripcion());
        return p;
    }

    private Map<String, Object> session(long patientId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", jwt.issuePortal(patientId));
        out.put("patient", me(patientId));
        return out;
    }

    /* ─────────────── Reservas ─────────────── */

    /** Horarios libres de un médico para un tratamiento en un día (según la política vigente). */
    public Map<String, Object> slots(long treatmentId, long doctorId, String day) {
        Map<String, Object> t = treatment(treatmentId);
        if (!repo.isActiveDoctor(doctorId)) throw AppException.notFound("Médico no disponible");
        LocalDate d = date(day);
        if (d == null) throw AppException.badRequest("Indica la fecha");
        int dur = (int) Rows.dbl(t, "duration_min");
        LocalDateTime now = LocalDateTime.now(props.zone());
        List<Map<String, Object>> busy = repo.busy(doctorId, d);
        List<String> free = new ArrayList<>();
        for (LocalTime start : politica.horariosDelDia(d, dur)) {
            LocalDateTime s = d.atTime(start);
            LocalDateTime e = s.plusMinutes(dur);
            try {
                politica.validarReserva(s, dur, now, 0);
            } catch (AppException ex) {
                continue;                                         // pasado, muy próximo o fuera de rango
            }
            boolean overlaps = busy.stream().anyMatch(x ->
                    LocalDateTime.parse(Rows.str(x, "start_at")).isBefore(e) && LocalDateTime.parse(Rows.str(x, "end_at")).isAfter(s));
            if (!overlaps) free.add(start.toString());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", d.toString());
        out.put("duration_min", dur);
        out.put("slots", free);
        return out;
    }

    @Transactional
    public Map<String, Object> book(long patientId, Body b) {
        b.require("treatment_id", "doctor_id", "date", "time");
        Map<String, Object> t = treatment(b.id("treatment_id"));
        long doctorId = b.id("doctor_id");
        if (!repo.isActiveDoctor(doctorId)) throw AppException.notFound("Médico no disponible");
        LocalDateTime start;
        try {
            start = LocalDate.parse(b.str("date")).atTime(LocalTime.parse(b.str("time")));
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Fecha u hora inválida", "VALIDATION");
        }
        int dur = (int) Rows.dbl(t, "duration_min");
        LocalDateTime now = LocalDateTime.now(props.zone());
        politica.validarReserva(start, dur, now, repo.activeAppointments(patientId, now));   // Strategy
        long id;
        try {
            id = repo.insertAppointment(patientId, doctorId, Rows.str(t, "name"), start, start.plusMinutes(dur));
        } catch (DataIntegrityViolationException e) {
            // la restricción de exclusión de PostgreSQL impide dos citas cruzadas del mismo médico
            throw AppException.conflict("Ese horario acaba de ser tomado. Elige otro, por favor.");
        }
        events.publish("portal.appointment.created", null, "AHOMcita", id,
                Map.of("patient_id", patientId, "service", Rows.str(t, "name"), "start", start.toString()));
        notifier.appointmentConfirmed(id);                      // confirmación por correo (tras confirmar la transacción)
        return repo.appointments(patientId).stream().filter(a -> Rows.id(a, "id") == id).findFirst().orElseThrow();
    }

    public List<Map<String, Object>> myAppointments(long patientId) {
        LocalDateTime now = LocalDateTime.now(props.zone());
        List<Map<String, Object>> list = repo.appointments(patientId);
        list.forEach(a -> {
            LocalDateTime s = LocalDateTime.parse(Rows.str(a, "start_at"));
            String st = Rows.str(a, "status");
            a.put("can_cancel", ("programada".equals(st) || "confirmada".equals(st)) && politica.puedeCancelar(s, now));
            a.put("upcoming", s.isAfter(now) && !"cancelada".equals(st));
        });
        return list;
    }

    @Transactional
    public void cancel(long patientId, long appointmentId) {
        Map<String, Object> a = repo.appointment(appointmentId, patientId);
        if (a == null) throw AppException.notFound("Cita no encontrada");
        String st = Rows.str(a, "status");
        if (!"programada".equals(st) && !"confirmada".equals(st)) throw AppException.conflict("Esta cita ya no se puede cancelar");
        if (!politica.puedeCancelar(LocalDateTime.parse(Rows.str(a, "start_at")), LocalDateTime.now(props.zone()))) {
            throw AppException.conflict("Solo puedes cancelar en línea hasta 2 horas antes. Comunícate con la clínica.");
        }
        repo.cancel(appointmentId);
        notifier.appointmentCancelled(appointmentId);
        events.publish("portal.appointment.cancelled", null, "AHOMcita", appointmentId, Map.of("patient_id", patientId));
    }

    private Map<String, Object> treatment(Long id) {
        Map<String, Object> t = id == null ? null : repo.treatment(id);
        if (t == null) throw AppException.notFound("Tratamiento no disponible");
        return t;
    }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Fecha inválida", "VALIDATION");
        }
    }
}
