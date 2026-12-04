package pe.respirabelleza.docs;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.clinical.ClinicalService;
import pe.respirabelleza.clinical.FileStorageService;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.security.AuthUser;
import pe.respirabelleza.security.JwtService;

/**
 * Presentaciones y documentos: biblioteca de la intranet, adjuntos de historiales y
 * sección pública de la página web. Los archivos se abren con enlaces firmados de 2 minutos.
 */
@RestController
public class DocumentController {

    private final DocumentService docs;
    private final ClinicalService clinical;
    private final FileStorageService files;
    private final PresentacionInspector inspector;
    private final JwtService jwt;
    private final DomainEvents events;

    public DocumentController(DocumentService docs, ClinicalService clinical, FileStorageService files,
                              PresentacionInspector inspector, JwtService jwt, DomainEvents events) {
        this.docs = docs;
        this.clinical = clinical;
        this.files = files;
        this.inspector = inspector;
        this.jwt = jwt;
        this.events = events;
    }

    /* ─────────── Biblioteca (intranet) ─────────── */

    @GetMapping("/api/documents")
    @PreAuthorize("hasAuthority('docs:view')")
    public Map<String, Object> list(@RequestParam(required = false) String q, @RequestParam(required = false) String category,
                                    @RequestParam(required = false) String kind) {
        return Map.of("items", docs.list(q, category, kind, false), "categories", docs.categories(false));
    }

    @PostMapping("/api/documents")
    @PreAuthorize("hasAuthority('docs:manage')")
    public ResponseEntity<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                      @RequestParam Map<String, String> form, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(docs.upload(file, Body.of(form), me));
    }

    @PatchMapping("/api/documents/{id}")
    @PreAuthorize("hasAuthority('docs:manage')")
    public Map<String, Object> update(@PathVariable long id, @RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return docs.update(id, Body.of(body), me);
    }

    @DeleteMapping("/api/documents/{id}")
    @PreAuthorize("hasAuthority('docs:manage')")
    public ResponseEntity<Void> remove(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        docs.remove(id, me);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/documents/{id}/thumbnail")
    @PreAuthorize("hasAuthority('docs:view')")
    public ResponseEntity<byte[]> thumbnail(@PathVariable long id) { return image(docs.thumbnail(id, false)); }

    @GetMapping("/api/documents/{id}/link")
    @PreAuthorize("hasAuthority('docs:view')")
    public Map<String, Object> link(@PathVariable long id, @RequestParam(defaultValue = "false") boolean download,
                                    @AuthenticationPrincipal AuthUser me) {
        return docs.link(id, download, me);
    }

    /* ─────────── Adjuntos de historiales ─────────── */

    @GetMapping("/api/records/{id}/thumbnail")
    @PreAuthorize("hasAuthority('records:view')")
    public ResponseEntity<byte[]> recordThumbnail(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        ClinicalService.StoredFile f = clinical.fileInfo(id);
        return image(docs.thumbnailOf(f.path().getFileName().toString(), kindOf(f)));
    }

    @GetMapping("/api/records/{id}/outline")
    @PreAuthorize("hasAuthority('records:view')")
    public PresentacionInspector.Inspeccion recordOutline(@PathVariable long id) {
        ClinicalService.StoredFile f = clinical.fileInfo(id);
        if (!f.path().toString().endsWith(".pptx")) throw AppException.badRequest("El adjunto no es una presentación PPTX");
        return inspector.inspeccionar(f.path());
    }

    @GetMapping("/api/records/{id}/link")
    @PreAuthorize("hasAuthority('records:view')")
    public Map<String, Object> recordLink(@PathVariable long id, @RequestParam(defaultValue = "false") boolean download,
                                          @AuthenticationPrincipal AuthUser me) {
        clinical.fileInfo(id);
        events.publish("record.file_downloaded", me.id(), "AHOMconsulta", id);
        return Map.of("url", "/api/files/" + jwt.issueFileLink("record:" + id, download));
    }

    /* ─────────── Página web pública ─────────── */

    @GetMapping("/api/public/documents")
    public Map<String, Object> publicList(@RequestParam(required = false) String q, @RequestParam(required = false) String category) {
        List<Map<String, Object>> items = docs.list(q, category, null, true);
        items.forEach(d -> d.remove("uploaded_by_name"));
        return Map.of("items", items, "categories", docs.categories(true));
    }

    @GetMapping("/api/public/documents/{id}/thumbnail")
    public ResponseEntity<byte[]> publicThumbnail(@PathVariable long id) { return image(docs.thumbnail(id, true)); }

    @GetMapping("/api/public/documents/{id}/file")
    public ResponseEntity<Resource> publicFile(@PathVariable long id, @RequestParam(defaultValue = "false") boolean download) {
        Map<String, Object> d = docs.existing(id, true);
        return serve(files.resolve(Rows.str(d, "file_path")), Rows.str(d, "file_name"), Rows.str(d, "file_mime"), download);
    }

    /* ─────────── Enlace firmado ─────────── */

    @GetMapping("/api/files/{token}")
    public ResponseEntity<Resource> open(@PathVariable String token) {
        JwtService.FileLink link = jwt.verifyFileLink(token);
        String[] parts = link.resource().split(":", 2);
        long id = Long.parseLong(parts[1]);
        if ("doc".equals(parts[0])) {
            Map<String, Object> d = docs.existing(id, false);
            return serve(files.resolve(Rows.str(d, "file_path")), Rows.str(d, "file_name"), Rows.str(d, "file_mime"), link.download());
        }
        if ("record".equals(parts[0])) {
            ClinicalService.StoredFile f = clinical.fileInfo(id);
            return serve(f.path(), f.name(), f.mime(), link.download());
        }
        throw AppException.notFound("Archivo no encontrado");
    }

    /** PDF e imágenes se abren en el navegador; Office se descarga (el navegador no lo muestra). */
    private static ResponseEntity<Resource> serve(Path path, String name, String mime, boolean download) {
        if (!Files.exists(path)) throw AppException.notFound("Archivo no encontrado en el servidor");
        boolean inline = !download && mime != null && (mime.equals("application/pdf") || mime.startsWith("image/"));
        ContentDisposition cd = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(name, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(mime == null ? "application/octet-stream" : mime))
            .header(HttpHeaders.CONTENT_DISPOSITION, cd.toString())
            .cacheControl(CacheControl.noStore())
            .body(new FileSystemResource(path));
    }

    private static ResponseEntity<byte[]> image(byte[] data) {
        if (data == null) return ResponseEntity.noContent().build();
        MediaType type = data.length > 3 && (data[0] & 0xFF) == 0x89 ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok().contentType(type).cacheControl(CacheControl.maxAge(Duration.ofMinutes(10))).body(data);
    }

    private static String kindOf(ClinicalService.StoredFile f) {
        FileStorageService.FileType t = FileStorageService.typeOf(f.path().getFileName().toString());
        return t == null ? null : t.kind();
    }
}
