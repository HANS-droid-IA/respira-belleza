package pe.respirabelleza.clinical;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.config.AppProperties;

/**
 * Almacenamiento seguro de archivos (historiales y biblioteca de presentaciones).
 * <ul>
 *   <li>Tipos permitidos: PDF, JPG, PNG, PowerPoint (PPT/PPTX), Word (DOC/DOCX) y Excel (XLS/XLSX).</li>
 *   <li>El tipo se decide por la EXTENSIÓN y se comprueba con la FIRMA real del contenido
 *       (bytes mágicos; en PPTX/DOCX/XLSX además se verifica la estructura interna del ZIP).
 *       Un ejecutable renombrado a .pptx se rechaza.</li>
 *   <li>Se guarda con un nombre aleatorio (UUID) fuera de la carpeta pública; solo se
 *       descarga por un endpoint autenticado y auditado.</li>
 * </ul>
 */
@Service
public class FileStorageService {

    /** Tipo de archivo admitido. */
    public record FileType(String ext, String mime, String kind, byte[] magic, String zipMarker) { }

    /** Resultado de guardar un archivo. */
    public record Stored(String storedName, String originalName, String mime, String kind, long size) { }

    private static final byte[] PK = {0x50, 0x4B, 0x03, 0x04};
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};

    public static final Map<String, FileType> TYPES = Map.ofEntries(
            Map.entry("pdf", new FileType("pdf", "application/pdf", "pdf", new byte[] {0x25, 0x50, 0x44, 0x46}, null)),
            Map.entry("jpg", new FileType("jpg", "image/jpeg", "img", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}, null)),
            Map.entry("jpeg", new FileType("jpg", "image/jpeg", "img", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}, null)),
            Map.entry("png", new FileType("png", "image/png", "img", new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47}, null)),
            Map.entry("pptx", new FileType("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "ppt", PK, "ppt/presentation.xml")),
            Map.entry("ppt", new FileType("ppt", "application/vnd.ms-powerpoint", "ppt", OLE, null)),
            Map.entry("docx", new FileType("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "doc", PK, "word/document.xml")),
            Map.entry("doc", new FileType("doc", "application/msword", "doc", OLE, null)),
            Map.entry("xlsx", new FileType("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xls", PK, "xl/workbook.xml")),
            Map.entry("xls", new FileType("xls", "application/vnd.ms-excel", "xls", OLE, null)));

    /** Tipos admitidos en historiales y biblioteca. */
    public static final Set<String> ALL_KINDS = Set.of("pdf", "img", "ppt", "doc", "xls");
    public static final long MAX_BYTES = 25L * 1024 * 1024;

    private final Path root;

    public FileStorageService(AppProperties props) throws IOException {
        this.root = Path.of(props.uploadsDir()).toAbsolutePath().normalize();
        Files.createDirectories(root);
    }

    /** Compatibilidad: guarda un adjunto de historial y devuelve el nombre en disco. */
    public String store(MultipartFile file) { return store(file, ALL_KINDS).storedName(); }

    /** Valida (extensión + firma + estructura) y guarda el archivo. */
    public Stored store(MultipartFile file, Set<String> allowedKinds) {
        String original = file.getOriginalFilename() == null ? "archivo" : Path.of(file.getOriginalFilename()).getFileName().toString();
        if (original.length() > 150) original = original.substring(original.length() - 150);
        int dot = original.lastIndexOf('.');
        String ext = dot < 0 ? "" : original.substring(dot + 1).toLowerCase(Locale.ROOT);
        FileType type = TYPES.get(ext);
        if (type == null || !allowedKinds.contains(type.kind())) {
            throw AppException.badRequest("Tipo de archivo no permitido. Usa PDF, JPG, PNG, PowerPoint (PPT/PPTX), Word o Excel.");
        }
        if (file.getSize() > MAX_BYTES) throw AppException.badRequest("El archivo supera los 25 MB");
        if (file.getSize() == 0) throw AppException.badRequest("El archivo está vacío");
        try (InputStream in = file.getInputStream()) {
            byte[] head = in.readNBytes(type.magic().length);
            for (int i = 0; i < type.magic().length; i++) {
                if (head.length <= i || head[i] != type.magic()[i]) {
                    throw AppException.badRequest("El contenido del archivo no coincide con su extensión ." + ext);
                }
            }
        } catch (IOException e) {
            throw AppException.badRequest("No se pudo leer el archivo");
        }
        if (type.zipMarker() != null) assertZipContains(file, type.zipMarker(), ext);
        String name = UUID.randomUUID() + "." + type.ext();
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, resolve(name), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo guardar el archivo", e);
        }
        return new Stored(name, original, type.mime(), type.kind(), file.getSize());
    }

    /** Un PPTX/DOCX/XLSX es un ZIP: se comprueba que tenga su parte principal (máx. 5000 entradas). */
    private static void assertZipContains(MultipartFile file, String marker, String ext) {
        try (ZipInputStream zip = new ZipInputStream(file.getInputStream())) {
            ZipEntry e;
            int n = 0;
            while ((e = zip.getNextEntry()) != null && n++ < 5000) {
                if (marker.equals(e.getName())) return;
            }
        } catch (IOException | IllegalArgumentException e) {
            throw AppException.badRequest("El archivo ." + ext + " está dañado o no es válido");
        }
        throw AppException.badRequest("El archivo no es un ." + ext + " válido");
    }

    /** Tipo (mime/kind) a partir del nombre guardado. */
    public static FileType typeOf(String storedName) {
        int dot = storedName == null ? -1 : storedName.lastIndexOf('.');
        return dot < 0 ? null : TYPES.get(storedName.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /** Ruta física segura (impide salir de la carpeta aunque la BD fuera manipulada). */
    public Path resolve(String storedName) {
        Path p = root.resolve(Path.of(storedName).getFileName().toString()).normalize();
        if (!p.startsWith(root)) throw AppException.badRequest("Ruta de archivo inválida");
        return p;
    }
}
