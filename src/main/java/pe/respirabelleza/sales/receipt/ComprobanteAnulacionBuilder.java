package pe.respirabelleza.sales.receipt;

import java.util.List;

/** Builder concreto: constancia de anulación (exige motivo y referencia del responsable). */
public class ComprobanteAnulacionBuilder extends ComprobanteBuilder {

    @Override
    protected TipoComprobante tipo() { return TipoComprobante.ANULACION; }

    @Override
    protected void validarEspecifico(List<String> errores) {
        if (motivo == null || motivo.isBlank()) errores.add("la anulación requiere un motivo");
        if (referencia == null || referencia.isBlank()) errores.add("la anulación requiere la referencia del responsable y la fecha");
    }
}
