package pe.respirabelleza.sales.receipt;

import org.springframework.http.MediaType;

/** Producto del Factory Method: representa un comprobante en un formato concreto. */
public interface GeneradorComprobante {
    String generar(Comprobante comprobante);
    MediaType tipoContenido();
    String extension();
}
