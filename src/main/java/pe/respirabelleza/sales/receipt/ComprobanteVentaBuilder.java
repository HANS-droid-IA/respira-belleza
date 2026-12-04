package pe.respirabelleza.sales.receipt;

import java.util.List;

/** Builder concreto: comprobante de una venta vigente. */
public class ComprobanteVentaBuilder extends ComprobanteBuilder {

    @Override
    protected TipoComprobante tipo() { return TipoComprobante.VENTA; }

    @Override
    protected void validarEspecifico(List<String> errores) {
        if (lineas.isEmpty()) errores.add("una venta debe tener al menos una línea");
        if (total != null && total.signum() <= 0) errores.add("el total de una venta debe ser mayor que cero");
        lineas.forEach(l -> {
            if (l.cantidad() <= 0) errores.add("cantidad inválida en " + l.descripcion());
        });
    }
}
