package pe.respirabelleza.bootstrap;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import pe.respirabelleza.clinical.FileStorageService;
import pe.respirabelleza.config.AppProperties;
import pe.respirabelleza.docs.DocumentRepository;
import pe.respirabelleza.docs.DocumentService;

/**
 * Presentaciones de demostración (PPTX con la marca, creadas para este proyecto):
 * 3 guías para pacientes publicadas en la web, su versión PDF y 2 documentos internos.
 * Solo se cargan si la biblioteca está vacía y {@code app.demo-data=true}.
 */
@Component
@Order(30)
public class DocumentsDemoLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DocumentsDemoLoader.class);

    /** archivo, título, descripción, categoría, visibilidad */
    private static final List<String[]> DOCS = List.of(
            new String[] {"guia-postoperatoria-rinoplastia.pptx", "Guía post operatoria de rinoplastia",
                "Cuidados de las primeras 48 horas, férula, actividad, señales de alerta y controles.", "Guías para pacientes", "publico"},
            new String[] {"guia-postoperatoria-rinoplastia.pdf", "Guía post operatoria de rinoplastia (PDF para imprimir)",
                "La misma guía en PDF, lista para imprimir o guardar en el celular.", "Guías para pacientes", "publico"},
            new String[] {"cuidados-endoscopia-nasal.pptx", "Cuidados después de la endoscopia nasal",
                "Qué esperar tras el procedimiento y cuándo volver a tus actividades.", "Guías para pacientes", "publico"},
            new String[] {"cuidado-piel-peeling.pptx", "Tu piel después de un peeling",
                "Protección solar, qué evitar y productos recomendados.", "Guías para pacientes", "publico"},
            new String[] {"protocolo-bioseguridad.pptx", "Protocolo de bioseguridad en consultorio",
                "Higiene de manos, equipos de protección, desinfección y registro.", "Protocolos", "personal"},
            new String[] {"induccion-personal-intranet.pptx", "Inducción al personal: uso de la intranet",
                "Cuenta, asistencia, pacientes, citas, ventas y documentos.", "Capacitación", "personal"});

    private final DocumentRepository repo;
    private final DocumentService docs;
    private final FileStorageService files;
    private final AppProperties props;
    private final JdbcClient jdbc;

    public DocumentsDemoLoader(DocumentRepository repo, DocumentService docs, FileStorageService files, AppProperties props,
                               JdbcClient jdbc) {
        this.repo = repo;
        this.docs = docs;
        this.files = files;
        this.props = props;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.demoData() || repo.count() > 0) return;
        Long gerente = jdbc.sql("SELECT id FROM \"AHOMcuenta\" WHERE username = 'gerente'").query(Long.class).optional().orElse(null);
        int n = 0;
        for (String[] d : DOCS) {
            ClassPathResource res = new ClassPathResource("demo-docs/" + d[0]);
            if (!res.exists()) continue;
            FileStorageService.FileType type = FileStorageService.typeOf(d[0]);
            String stored = UUID.randomUUID() + "." + type.ext();
            try (InputStream in = res.getInputStream()) {
                Files.copy(in, files.resolve(stored), StandardCopyOption.REPLACE_EXISTING);
                long size = Files.size(files.resolve(stored));
                docs.register(new FileStorageService.Stored(stored, d[0], type.mime(), type.kind(), size), d[1], d[2], d[3], d[4], gerente);
                n++;
            } catch (Exception e) {
                log.warn("No se pudo cargar el documento de demostración {}: {}", d[0], e.getMessage());
            }
        }
        if (n > 0) log.info("Biblioteca: {} presentaciones/documentos de demostración cargados", n);
    }
}
