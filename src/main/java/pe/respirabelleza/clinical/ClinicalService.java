package pe.respirabelleza.clinical;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.security.AuthUser;

/**
 * Pacientes e historiales médicos. Ver un historial o descargar un adjunto
 * es un evento auditable (datos sensibles).
 */
@Service
public class ClinicalService {

    /** Descarga segura: archivo físico, nombre original y tipo. */
    public record StoredFile(Path path, String name, String mime) { }

    private final ClinicalRepository repo;
    private final FileStorageService files;
    private final DomainEvents events;

    public ClinicalService(ClinicalRepository repo, FileStorageService files, DomainEvents events) {
        this.repo = repo;
        this.files = files;
        this.events = events;
    }

    /* ───────── Pacientes ───────── */

    public List<Map<String, Object>> search(String q) {
        return repo.searchPatients(q == null ? null : q.substring(0, Math.min(60, q.length())));
    }

    public Map<String, Object> get(long id) {
        Map<String, Object> p = repo.findPatient(id);
        if (p == null) throw AppException.notFound("Paciente no encontrado");
        return p;
    }

    public Map<String, Object> create(Body b, AuthUser actor) {
        b.require("dni", "full_name");
        String dni = b.str("dni");
        if (!dni.matches("^[0-9A-Za-z]{6,15}$")) throw AppException.badRequest("Documento de identidad no válido");
        String email = b.str("email", 120);
        if (email != null && !Body.EMAIL.matcher(email).matches()) throw AppException.badRequest("Correo del paciente no válido");
        assertNotDuplicated(dni, email, b.str("phone", 20), null);
        long id = repo.insertPatient(dni, b.str("full_name", 120), date(b.str("birth_date")), b.str("phone", 20),
                email, b.str("allergies", 500), actor.id());
        events.publish("patient.created", actor.id(), "AHOMpaciente", id);
        return repo.findPatient(id);
    }

    /** Mensaje claro si el DNI, correo o celular ya pertenecen a otro paciente. */
    private void assertNotDuplicated(String dni, String email, String phone, Long exceptId) {
        Map<String, Object> d;
        if (dni != null && (d = repo.findDuplicate("dni", dni, exceptId)) != null) {
            throw new AppException(409, "DUPLICATE_DNI", "Ya existe un paciente con el documento " + dni + ": "
                    + Rows.str(d, "full_name") + ". Búscalo en la lista en lugar de registrarlo otra vez.", Map.of("field", "dni"));
        }
        if (email != null && !email.isBlank() && (d = repo.findDuplicate("email", email, exceptId)) != null) {
            throw new AppException(409, "DUPLICATE_EMAIL", "El correo " + email + " ya está registrado para el paciente "
                    + Rows.str(d, "full_name") + " (DNI " + Rows.str(d, "dni") + ").", Map.of("field", "email"));
        }
        if (phone != null && phone.replaceAll("\\D", "").length() >= 7 && (d = repo.findDuplicate("phone", phone, exceptId)) != null) {
            throw new AppException(409, "DUPLICATE_PHONE", "El celular " + phone + " ya está registrado para el paciente "
                    + Rows.str(d, "full_name") + " (DNI " + Rows.str(d, "dni") + ").", Map.of("field", "phone"));
        }
    }

    public Map<String, Object> update(long id, Body b, AuthUser actor) {
        get(id);
        Map<String, Object> ch = new HashMap<>();
        if (b.has("full_name")) ch.put("full_name", b.str("full_name", 120));
        if (b.present("birth_date")) ch.put("birth_date", date(b.str("birth_date")));
        if (b.present("phone")) {
            assertNotDuplicated(null, null, b.str("phone", 20), id);
            ch.put("phone", b.str("phone", 20));
        }
        if (b.present("email")) {
            String email = b.str("email", 120);
            if (email != null && !Body.EMAIL.matcher(email).matches()) throw AppException.badRequest("Correo del paciente no válido");
            assertNotDuplicated(null, email, null, id);
            ch.put("email", email);
        }
        if (b.present("allergies")) ch.put("allergies", b.str("allergies", 500));
        repo.updatePatient(id, ch);
        events.publish("patient.updated", actor.id(), "AHOMpaciente", id);
        return repo.findPatient(id);
    }

    /* ───────── Historiales ───────── */

    public List<Map<String, Object>> records(long patientId, AuthUser actor) {
        get(patientId);
        events.publish("records.viewed", actor.id(), "AHOMpaciente", patientId);
        return repo.recordsByPatient(patientId);
    }

    public Map<String, Object> createRecord(long patientId, Body b, MultipartFile file, AuthUser actor) {
        get(patientId);
        b.require("title");
        boolean hasFile = file != null && !file.isEmpty();
        FileStorageService.Stored st = hasFile ? files.store(file, FileStorageService.ALL_KINDS) : null;
        String stored = st == null ? null : st.storedName();
        String original = st == null ? null : st.originalName();

        long id = repo.insertRecord(patientId, actor.id(), b.str("title", 150), b.str("diagnosis", 5000),
                b.str("treatment", 5000), b.str("notes", 5000), stored, original, st == null ? null : st.mime());
        events.publish("record.created", actor.id(), "AHOMconsulta", id,
                Map.of("patientId", patientId, "file", hasFile));
        return repo.findRecord(id);
    }

    /** Archivo adjunto de un historial (sin auditar; quien lo use decide si audita). */
    public StoredFile fileInfo(long recordId) {
        Map<String, Object> rec = repo.findRecord(recordId);
        if (rec == null || rec.get("file_path") == null) throw AppException.notFound("Archivo no encontrado");
        Path path = files.resolve(Rows.str(rec, "file_path"));
        if (!Files.exists(path)) throw AppException.notFound("Archivo no encontrado en el servidor");
        return new StoredFile(path, Rows.str(rec, "file_name"), Rows.str(rec, "file_mime"));
    }

    public StoredFile file(long recordId, AuthUser actor) {
        Map<String, Object> rec = repo.findRecord(recordId);
        if (rec == null || rec.get("file_path") == null) throw AppException.notFound("Archivo no encontrado");
        Path path = files.resolve(Rows.str(rec, "file_path"));
        if (!Files.exists(path)) throw AppException.notFound("Archivo no encontrado en el servidor");
        events.publish("record.file_downloaded", actor.id(), "AHOMconsulta", recordId);
        return new StoredFile(path, Rows.str(rec, "file_name"), Rows.str(rec, "file_mime"));
    }

    private static LocalDate date(String s) {
        try {
            return s == null ? null : LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Fecha inválida (AAAA-MM-DD)");
        }
    }
}
