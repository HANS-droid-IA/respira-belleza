package pe.respirabelleza.clinical;

import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import pe.respirabelleza.common.Body;
import pe.respirabelleza.security.AuthUser;

/** Pacientes, historiales médicos y descarga protegida de adjuntos. */
@RestController
@RequestMapping("/api")
public class ClinicalController {

    private final ClinicalService service;

    public ClinicalController(ClinicalService service) { this.service = service; }

    @GetMapping("/patients")
    @PreAuthorize("hasAuthority('patients:view')")
    public List<Map<String, Object>> search(@RequestParam(required = false) String q) {
        return service.search(q);
    }

    @PostMapping("/patients")
    @PreAuthorize("hasAuthority('patients:manage')")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body, @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(Body.of(body), me));
    }

    @GetMapping("/patients/{id}")
    @PreAuthorize("hasAuthority('patients:view')")
    public Map<String, Object> get(@PathVariable long id) {
        return service.get(id);
    }

    @PatchMapping("/patients/{id}")
    @PreAuthorize("hasAuthority('patients:manage')")
    public Map<String, Object> update(@PathVariable long id, @RequestBody Map<String, Object> body,
                                      @AuthenticationPrincipal AuthUser me) {
        return service.update(id, Body.of(body), me);
    }

    @GetMapping("/patients/{id}/records")
    @PreAuthorize("hasAuthority('records:view')")
    public List<Map<String, Object>> records(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        return service.records(id, me);
    }

    /** Formulario multipart: campos de texto + archivo opcional "file". */
    @PostMapping(path = "/patients/{id}/records", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('records:create')")
    public ResponseEntity<Map<String, Object>> createRecord(@PathVariable long id,
                                                            @RequestParam Map<String, String> fields,
                                                            @RequestPart(name = "file", required = false) MultipartFile file,
                                                            @AuthenticationPrincipal AuthUser me) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createRecord(id, Body.of(fields), file, me));
    }

    @GetMapping("/records/{id}/file")
    @PreAuthorize("hasAuthority('records:view')")
    public ResponseEntity<Resource> download(@PathVariable long id, @AuthenticationPrincipal AuthUser me) {
        ClinicalService.StoredFile f = service.file(id, me);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.mime()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(f.name(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new FileSystemResource(f.path()));
    }
}
