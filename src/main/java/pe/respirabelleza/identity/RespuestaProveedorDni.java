package pe.respirabelleza.identity;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Formato EXTERNO (Adaptee). Los proveedores usan nombres de campos distintos; los
 * alias cubren las variantes más comunes. Si su proveedor usa otros, solo cambia esta clase.
 * Decolecta (api.decolecta.com/v1/reniec/dni?numero=…) responde: document_number, first_name,
 * first_last_name, second_last_name y full_name.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RespuestaProveedorDni(
        @JsonAlias({"numeroDocumento", "numero_documento", "document_number", "dni", "numero"}) String documento,
        @JsonAlias({"nombres", "first_name", "nombre"}) String nombres,
        @JsonAlias({"apellidoPaterno", "apellido_paterno", "first_last_name"}) String apellidoPaterno,
        @JsonAlias({"apellidoMaterno", "apellido_materno", "second_last_name"}) String apellidoMaterno) { }
