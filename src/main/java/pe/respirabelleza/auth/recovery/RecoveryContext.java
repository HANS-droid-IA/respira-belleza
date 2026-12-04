package pe.respirabelleza.auth.recovery;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import pe.respirabelleza.common.AppException;

/**
 * Contexto del patrón Strategy: Spring inyecta todas las implementaciones de
 * {@link RecoveryStrategy} y aquí se elige la pedida por el usuario.
 */
@Component
public class RecoveryContext {

    private final Map<String, RecoveryStrategy> strategies;

    public RecoveryContext(List<RecoveryStrategy> all) {
        this.strategies = all.stream().collect(Collectors.toMap(RecoveryStrategy::method, Function.identity()));
    }

    public String start(String method, String identifier, String reason) {
        RecoveryStrategy s = method == null ? null : strategies.get(method);
        if (s == null) throw AppException.badRequest("Método de recuperación no válido");
        return s.start(identifier, reason);
    }
}
