package pe.respirabelleza.identity;

import java.util.Optional;

/**
 * Interfaz objetivo (Target) del patrón ADAPTER. La lógica de negocio
 * ({@link IdentityService}) depende solo de ella, nunca del JSON de un proveedor concreto.
 */
public interface ConsultaIdentidadPort {

    /** @return datos si el DNI existe; vacío si el proveedor no lo encontró. */
    Optional<IdentidadPersona> consultarPorDni(String dni);

    /** Nombre de la fuente mostrado al usuario (transparencia sobre el origen del dato). */
    String nombreFuente();

    boolean esProveedorPruebas();
}
