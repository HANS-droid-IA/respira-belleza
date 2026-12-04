package pe.respirabelleza.auth.recovery;

/**
 * Método de recuperación de contraseña.
 *
 * <p>Patrón <b>Strategy</b>: cada método ("email", "gerente") implementa esta
 * interfaz y {@link RecoveryContext} elige el adecuado. Agregar un método
 * nuevo (p. ej. SMS) es crear otra clase {@code @Component}, sin tocar el resto.
 *
 * <p>Seguridad: las respuestas son SIEMPRE genéricas para no revelar si un
 * usuario o correo existe (evita la enumeración de cuentas).
 */
public interface RecoveryStrategy {

    /** Código del método ("email" | "gerente"). */
    String method();

    /**
     * Inicia la recuperación.
     *
     * @param identifier usuario o correo escrito por la persona
     * @param reason     motivo opcional
     * @return mensaje genérico para mostrar
     */
    String start(String identifier, String reason);
}
