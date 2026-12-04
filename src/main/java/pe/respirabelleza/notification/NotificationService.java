package pe.respirabelleza.notification;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import jakarta.annotation.PreDestroy;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;
import pe.respirabelleza.config.ComercialProperties;

/**
 * Avisos automáticos de la clínica (PATRÓN FACADE sobre la Abstract Factory de canales):
 * <ul>
 *   <li><b>Bienvenida</b> al registrarse un paciente en la web o al crear una cuenta del personal.</li>
 *   <li><b>Confirmación de cita</b> cada vez que se reserva (web o intranet), con los detalles y las
 *       ACCIONES DISPONIBLES (ver, cancelar hasta 2 h antes, reprogramar, indicaciones previas).</li>
 *   <li><b>Cancelación</b> de cita.</li>
 * </ul>
 * Cada aviso se registra en "AHOMnotificacion" (una fila por canal) dentro de la transacción del
 * negocio y se ENVÍA DESPUÉS de confirmarla, en segundo plano: si el correo tarda o falla,
 * la reserva no se ve afectada. Sin credenciales el canal queda en estado "simulado" (modo demostración).
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final Locale ES = Locale.forLanguageTag("es-PE");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", ES);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final NotificationRepository repo;
    private final NotificacionConfig.Canales canales;
    private final AppProperties app;
    private final ComercialProperties clinica;
    private final FormateadorTextoPlano texto = new FormateadorTextoPlano();
    private final ExecutorService envios = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "notificaciones");
        t.setDaemon(true);
        return t;
    });

    public NotificationService(NotificationRepository repo, NotificacionConfig.Canales canales, AppProperties app,
                               ComercialProperties clinica) {
        this.repo = repo;
        this.canales = canales;
        this.app = app;
        this.clinica = clinica;
    }

    @PreDestroy
    void shutdown() { envios.shutdown(); }

    /* ═════════════ Avisos ═════════════ */

    public void welcomePatient(long patientId) {
        Map<String, Object> p = repo.patient(patientId);
        if (p == null) return;
        Map<String, String> datos = new LinkedHashMap<>();
        datos.put("Paciente", Rows.str(p, "full_name"));
        datos.put("Documento", Rows.str(p, "dni"));
        datos.put("Correo de acceso", Rows.str(p, "email"));
        Mensaje m = new Mensaje("¡Bienvenido/a a Respira Belleza!",
                "Hola " + nombre(Rows.str(p, "full_name")) + ", tu cuenta de paciente ya está activa.", datos,
                List.of("Reservar tu primera cita: " + url("/mi-cuenta#reservar"),
                        "Ver tratamientos, duración y precios: " + url("/tratamientos"),
                        "Revisar o cancelar tus citas cuando quieras: " + url("/mi-cuenta#citas"),
                        "Conocer los productos recomendados: " + url("/productos"),
                        "Por seguridad, tu cuenta se bloquea 15 minutos al 4.º intento fallido de contraseña"),
                pie());
        queue("bienvenida", patientId, null, null, Rows.str(p, "email"), m);
    }

    public void welcomeStaff(Map<String, Object> user) {
        Map<String, String> datos = new LinkedHashMap<>();
        datos.put("Nombre", Rows.str(user, "full_name"));
        datos.put("Usuario", Rows.str(user, "username"));
        datos.put("Rol", Rows.str(user, "role_label") != null ? Rows.str(user, "role_label") : Rows.str(user, "role"));
        Mensaje m = new Mensaje("¡Bienvenido/a al equipo de Respira Belleza!",
                "Hola " + nombre(Rows.str(user, "full_name")) + ", ya tienes una cuenta en la intranet de la clínica.", datos,
                List.of("Ingresar a la intranet: " + url("/intranet/"),
                        "En tu primer ingreso el sistema te pedirá cambiar la contraseña temporal que te entregó gerencia",
                        "Marcar tu ingreso y salida en «Mi asistencia»",
                        "Si olvidas tu contraseña, recupérala por correo o pide permiso a gerencia"),
                pie());
        queue("bienvenida", null, Rows.id(user, "id"), null, Rows.str(user, "email"), m);
    }

    public void appointmentConfirmed(long appointmentId) {
        Map<String, Object> c = repo.appointment(appointmentId);
        if (c == null) return;
        Map<String, Object> p = repo.patient(Rows.id(c, "patient_id"));
        LocalDateTime start = LocalDateTime.parse(Rows.str(c, "start_at"));
        LocalDateTime end = LocalDateTime.parse(Rows.str(c, "end_at"));
        Map<String, String> datos = new LinkedHashMap<>();
        datos.put("Tratamiento", Rows.str(c, "service"));
        datos.put("Especialista", Rows.str(c, "doctor_name") + " · " + Rows.str(c, "doctor_specialty"));
        datos.put("Fecha", cap(start.format(FECHA)));
        datos.put("Hora", start.format(HORA) + " a " + end.format(HORA));
        if (c.get("price") != null) datos.put("Precio referencial", String.format(ES, "S/ %.2f", Rows.dbl(c, "price")));
        datos.put("N.° de cita", "#" + appointmentId);
        if (Rows.str(c, "requirements") != null) datos.put("Indicaciones previas", Rows.str(c, "requirements"));
        List<String> acciones = new ArrayList<>(List.of(
                "Ver el detalle de tu cita: " + url("/mi-cuenta#citas"),
                "Cancelarla en línea hasta 2 horas antes, desde «Mis citas»",
                "Reprogramar: cancela y elige otro horario en " + url("/mi-cuenta#reservar")
                        + (clinica.telefono() != null && !clinica.telefono().isBlank() ? " o llámanos al " + clinica.telefono() : ""),
                "Llegar 10 minutos antes con tu DNI"));
        if (Rows.str(c, "requirements") != null) acciones.add("Seguir las indicaciones previas indicadas arriba");
        Mensaje m = new Mensaje("Cita confirmada · Respira Belleza",
                "Hola " + nombre(Rows.str(p, "full_name")) + ", tu cita quedó reservada.", datos, acciones, pie());
        queue("cita_confirmada", Rows.id(p, "id"), null, appointmentId, Rows.str(p, "email"), m);
    }

    public void appointmentCancelled(long appointmentId) {
        Map<String, Object> c = repo.appointment(appointmentId);
        if (c == null) return;
        Map<String, Object> p = repo.patient(Rows.id(c, "patient_id"));
        LocalDateTime start = LocalDateTime.parse(Rows.str(c, "start_at"));
        Map<String, String> datos = new LinkedHashMap<>();
        datos.put("Tratamiento", Rows.str(c, "service"));
        datos.put("Fecha y hora", cap(start.format(FECHA)) + " · " + start.format(HORA));
        datos.put("N.° de cita", "#" + appointmentId);
        Mensaje m = new Mensaje("Cita cancelada · Respira Belleza",
                "Hola " + nombre(Rows.str(p, "full_name")) + ", tu cita fue cancelada.", datos,
                List.of("Reservar un nuevo horario: " + url("/mi-cuenta#reservar"),
                        "Ver tus citas: " + url("/mi-cuenta#citas")), pie());
        queue("cita_cancelada", Rows.id(p, "id"), null, appointmentId, Rows.str(p, "email"), m);
    }

    /** Canales por los que se avisará a un paciente (para mostrarlo en pantalla). */
    public List<Map<String, Object>> channelsFor(long patientId) {
        Map<String, Object> p = repo.patient(patientId);
        List<Map<String, Object>> out = new ArrayList<>();
        if (p == null) return out;
        if (Rows.str(p, "email") != null) out.add(Map.of("channel", "email", "destination", Rows.str(p, "email"), "real", canales.emailReal()));
        return out;
    }

    public Map<String, Object> channelStatus() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("email", canales.emailReal() ? "real" : "demostracion");
        out.put("stats", repo.stats());
        return out;
    }

    /** Reintenta un aviso con error. */
    public Map<String, Object> retry(long id) {
        Map<String, Object> n = repo.find(id);
        if (n == null) throw AppException.notFound("Notificación no encontrada");
        if (!"error".equals(Rows.str(n, "status"))) throw AppException.conflict("Solo se reintentan avisos con error");
        Mensaje m = new Mensaje(Rows.str(n, "subject"), null, Map.of(), List.of(), null);
        String body = Rows.str(n, "body");
        envios.submit(() -> deliver(id, Rows.str(n, "channel"), Rows.str(n, "destination"), m, body, Rows.str(n, "kind")));
        return n;
    }

    /* ═════════════ Registro y envío ═════════════ */

    /**
     * Registra el aviso por correo y programa el envío para DESPUÉS del commit (si la reserva o el registro
     * se revierten, no sale ningún correo). Un aviso repetido (misma bienvenida o misma cita) no se registra
     * ni se envía dos veces. Sin correo de contacto, el aviso queda solo como registro interno.
     */
    private void queue(String kind, Long patientId, Long accountId, Long appointmentId, String email, Mensaje m) {
        String body = texto.formatear(m);
        if (email == null || email.isBlank()) {
            Long id = repo.insert(patientId, accountId, appointmentId, kind, "interno", null, m.titulo(), body, "simulado");
            if (id != null) log.info("Aviso #{} sin correo: solo queda registrado en el sistema", id);
            return;
        }
        String st = canales.emailReal() ? "pendiente" : "simulado";
        Long id = repo.insert(patientId, accountId, appointmentId, kind, "email", email, m.titulo(), body, st);
        if (id == null) { log.info("Aviso '{}' por correo ya registrado: se evita el duplicado", kind); return; }
        if (!canales.emailReal()) return;
        Runnable job = () -> envios.submit(() -> deliver(id, "email", email, m, body, kind));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { job.run(); }
            });
        } else {
            job.run();
        }
    }

    /** Envía el correo y actualiza el estado (enviado / error con la explicación). */
    private void deliver(long id, String channel, String destination, Mensaje m, String plainBody, String kind) {
        if (!"email".equals(channel) || canales.email() == null) return;
        if (!repo.claim(id)) return;                                   // ya enviado (evita un doble envío)
        try {
            if (m.datos().isEmpty() && m.saludo() == null) {            // reintento: se reenvía el texto guardado
                canales.email().crearNotificador().enviar(destination, m.titulo(), "<pre style=\"font-family:Arial\">"
                        + org.springframework.web.util.HtmlUtils.htmlEscape(plainBody) + "</pre>");
            } else {
                canales.email().notificar(destination, m);
            }
            repo.markSent(id);
            log.info("Aviso #{} ({}) enviado por correo", id, kind);
        } catch (RuntimeException e) {
            log.warn("Aviso #{} ({}) por correo no enviado: {}", id, kind, e.getMessage());
            repo.markError(id, EmailDiagnostico.explicar(e));
        }
    }

    private String url(String path) { return app.url().replaceAll("/+$", "") + path; }

    private String pie() {
        return clinica.nombreEmpresa() + " · " + clinica.direccion() + " · " + clinica.horario()
                + (clinica.telefono() != null && !clinica.telefono().isBlank() ? " · Tel. " + clinica.telefono() : "");
    }

    private static String nombre(String full) {
        if (full == null || full.isBlank()) return "";
        String first = full.trim().split("\\s+")[0];
        return first.substring(0, 1).toUpperCase(ES) + first.substring(1).toLowerCase(ES);
    }

    private static String cap(String s) { return s == null || s.isEmpty() ? s : s.substring(0, 1).toUpperCase(ES) + s.substring(1); }
}
