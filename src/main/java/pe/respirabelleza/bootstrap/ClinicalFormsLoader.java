package pe.respirabelleza.bootstrap;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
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
import pe.respirabelleza.clinical.RinoEvaluacionService;
import pe.respirabelleza.docs.DocumentService;

/**
 * Registra en la biblioteca de documentos (solo personal) el formato Word original de la clínica
 * "Evaluación para rinoplastia", para descargarlo e imprimirlo en blanco. Se ejecuta siempre
 * (no es dato de demostración) y solo si aún no está registrado.
 */
@Component
@Order(31)
public class ClinicalFormsLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ClinicalFormsLoader.class);

    private final JdbcClient jdbc;
    private final DocumentService docs;
    private final FileStorageService files;

    public ClinicalFormsLoader(JdbcClient jdbc, DocumentService docs, FileStorageService files) {
        this.jdbc = jdbc;
        this.docs = docs;
        this.files = files;
    }

    @Override
    public void run(ApplicationArguments args) {
        String name = RinoEvaluacionService.PLANTILLA;
        long exists = jdbc.sql("SELECT count(*) FROM \"AHOMdocumento\" WHERE file_name = :f")
            .param("f", name).query(Long.class).single();
        ClassPathResource res = new ClassPathResource("clinical-forms/" + name);
        if (exists > 0 || !res.exists()) return;
        FileStorageService.FileType type = FileStorageService.typeOf(name);
        String stored = UUID.randomUUID() + "." + type.ext();
        try (InputStream in = res.getInputStream()) {
            Files.copy(in, files.resolve(stored), StandardCopyOption.REPLACE_EXISTING);
            long size = Files.size(files.resolve(stored));
            docs.register(new FileStorageService.Stored(stored, name, type.mime(), type.kind(), size),
                    "Formato: Evaluación para rinoplastia (Word)",
                    "Formato oficial de la clínica para imprimir en blanco. La versión digital se llena en Pacientes → historial.",
                    "Formatos clínicos", "personal", null);
            log.info("Formato clínico registrado en la biblioteca: {}", name);
        } catch (Exception e) {
            log.warn("No se pudo registrar el formato clínico {}: {}", name, e.getMessage());
        }
    }
}
