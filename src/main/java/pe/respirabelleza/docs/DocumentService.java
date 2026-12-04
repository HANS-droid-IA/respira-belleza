package pe.respirabelleza.docs;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.clinical.FileStorageService;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Json;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.security.AuthUser;
import pe.respirabelleza.security.JwtService;

/**
 * Biblioteca de presentaciones y documentos.
 * <ul>
 *   <li><b>personal</b>: visibles para todo el equipo en la intranet (protocolos, capacitaciones).</li>
 *   <li><b>publico</b>: además se muestran en la página web, sección «Guías y presentaciones».</li>
 * </ul>
 * Las presentaciones PPTX se inspeccionan al subirlas (miniatura + texto de cada diapositiva).
 */
@Service
public class DocumentService {

    private static final List<String> AUDIENCES = List.of("personal", "publico");

    private final DocumentRepository repo;
    private final FileStorageService files;
    private final PresentacionInspector inspector;
    private final JwtService jwt;
    private final DomainEvents events;

    public DocumentService(DocumentRepository repo, FileStorageService files, PresentacionInspector inspector,
                           JwtService jwt, DomainEvents events) {
        this.repo = repo;
        this.files = files;
        this.inspector = inspector;
        this.jwt = jwt;
        this.events = events;
    }

    public List<Map<String, Object>> list(String q, String category, String kind, boolean onlyPublic) {
        return repo.list(q, category, kind, onlyPublic);
    }

    public List<String> categories(boolean onlyPublic) { return repo.categories(onlyPublic); }

    public Map<String, Object> upload(MultipartFile file, Body b, AuthUser me) {
        if (file == null || file.isEmpty()) throw AppException.badRequest("Selecciona un archivo", "VALIDATION");
        b.require("title");
        String audience = audience(b.str("audience"));
        FileStorageService.Stored st = files.store(file, FileStorageService.ALL_KINDS);
        return register(st, b.str("title", 150), b.str("description", 500), category(b.str("category")), audience, me.id());
    }

    /** Registra un archivo ya guardado (lo usa también la carga de documentos de demostración). */
    public Map<String, Object> register(FileStorageService.Stored st, String title, String description, String category,
                                        String audience, Long by) {
        Integer slides = null;
        String outline = null;
        boolean preview = "img".equals(st.kind());
        if (st.storedName().endsWith(".pptx")) {
            PresentacionInspector.Inspeccion ins = inspector.inspeccionar(files.resolve(st.storedName()));
            slides = ins.slideCount();
            outline = Json.write(ins.slides().stream()                       // Json solo serializa mapas/listas
                    .map(d -> Map.of("n", d.n(), "title", d.title(), "lines", d.lines())).toList());
            preview = ins.hasThumbnail();
        }
        long id = repo.insert(title, description, category, audience, st.storedName(), st.originalName(), st.mime(),
                st.kind(), st.size(), slides, outline, preview, by);
        if (by != null) events.publish("document.uploaded", by, "AHOMdocumento", id, Map.of("title", title, "audience", audience));
        return repo.find(id);
    }

    public Map<String, Object> update(long id, Body b, AuthUser me) {
        existing(id, false);
        Map<String, Object> ch = new HashMap<>();
        if (b.has("title")) ch.put("title", b.str("title", 150));
        if (b.present("description")) ch.put("description", b.str("description", 500));
        if (b.has("category")) ch.put("category", category(b.str("category")));
        if (b.has("audience")) ch.put("audience", audience(b.str("audience")));
        repo.update(id, ch);
        Map<String, Object> det = new HashMap<>();
        ch.forEach((k, v) -> det.put(k, String.valueOf(v)));
        events.publish("document.updated", me.id(), "AHOMdocumento", id, det);
        return repo.find(id);
    }

    public void remove(long id, AuthUser me) {
        existing(id, false);
        repo.update(id, Map.of("active", false));
        events.publish("document.removed", me.id(), "AHOMdocumento", id);
    }

    public Map<String, Object> existing(long id, boolean onlyPublic) {
        Map<String, Object> d = repo.find(id);
        if (d == null || !Rows.bool(d, "active") || (onlyPublic && !"publico".equals(Rows.str(d, "audience")))) {
            throw AppException.notFound("Documento no encontrado");
        }
        return d;
    }

    /** Miniatura: portada del PPTX o la propia imagen. */
    public byte[] thumbnail(long id, boolean onlyPublic) {
        Map<String, Object> d = existing(id, onlyPublic);
        return thumbnailOf(Rows.str(d, "file_path"), Rows.str(d, "file_kind"));
    }

    public byte[] thumbnailOf(String storedName, String kind) {
        Path p = files.resolve(storedName);
        if (!Files.exists(p)) return null;
        try {
            if (storedName.endsWith(".pptx")) return inspector.miniatura(p);
            if ("img".equals(kind) && Files.size(p) < 6 * 1024 * 1024) return Files.readAllBytes(p);
        } catch (java.io.IOException e) {
            return null;
        }
        return null;
    }

    /** Enlace firmado (2 min) para abrir o descargar en una pestaña nueva. */
    public Map<String, Object> link(long id, boolean download, AuthUser me) {
        existing(id, false);
        events.publish("document.opened", me.id(), "AHOMdocumento", id);
        return Map.of("url", "/api/files/" + jwt.issueFileLink("doc:" + id, download));
    }

    private static String audience(String a) {
        String v = a == null || a.isBlank() ? "personal" : a;
        if (!AUDIENCES.contains(v)) throw AppException.badRequest("Visibilidad inválida (personal o publico)", "VALIDATION");
        return v;
    }

    private static String category(String c) {
        if (c == null || c.isBlank()) return "General";
        return c.length() > 40 ? c.substring(0, 40) : c;
    }
}
