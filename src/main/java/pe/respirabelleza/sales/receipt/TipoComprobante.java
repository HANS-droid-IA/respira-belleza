package pe.respirabelleza.sales.receipt;

/** Tipos de comprobante que puede construir el Builder. */
public enum TipoComprobante {
    VENTA("COMPROBANTE INTERNO DE VENTA"),
    ANULACION("CONSTANCIA DE ANULACIÓN DE VENTA");

    private final String titulo;

    TipoComprobante(String titulo) { this.titulo = titulo; }

    public String getTitulo() { return titulo; }
}
