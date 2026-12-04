package pe.respirabelleza.sales.receipt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;
import pe.respirabelleza.config.ComercialProperties;

/**
 * Director del Builder: define el ORDEN de construcción a partir de una venta
 * leída de "AHOMventa" + "AHOMdetalle" y elige el builder concreto según su estado.
 */
@Component
public class ComprobanteDirector {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final ComercialProperties comercial;
    private final AppProperties app;

    public ComprobanteDirector(ComercialProperties comercial, AppProperties app) {
        this.comercial = comercial;
        this.app = app;
    }

    @SuppressWarnings("unchecked")
    public Comprobante construir(Map<String, Object> venta) {
        boolean anulada = "anulada".equals(Rows.str(venta, "status"));
        ComprobanteBuilder builder = anulada ? new ComprobanteAnulacionBuilder() : new ComprobanteVentaBuilder();

        builder.numero(Rows.str(venta, "code"))
                .empresa(comercial.nombreEmpresa(), comercial.ruc())
                .fecha(local(Rows.str(venta, "sold_at")))
                .vendedor(Rows.str(venta, "seller_name"))
                .estado(Rows.str(venta, "status").toUpperCase())
                .cliente(Rows.str(venta, "patient_name"), Rows.str(venta, "patient_dni"));

        for (Map<String, Object> d : (List<Map<String, Object>>) venta.get("items")) {
            builder.agregarLinea(Rows.str(d, "product_name"), (int) Rows.dbl(d, "quantity"),
                    money(d, "unit_price"), money(d, "subtotal"));
        }
        builder.totales(money(venta, "subtotal"), money(venta, "discount"), money(venta, "tax"), money(venta, "total"));

        if (anulada) {
            String cuando = Rows.str(venta, "voided_at");
            builder.motivo(Rows.str(venta, "void_reason"))
                    .referencia("Anulada por " + nvl(Rows.str(venta, "voided_by_name"))
                            + " el " + (cuando == null ? "-" : local(cuando).format(FMT)));
        }
        return builder.build();
    }

    /** timestamptz (ISO-8601) → hora local de la clínica. */
    private LocalDateTime local(String iso) {
        return OffsetDateTime.parse(iso).atZoneSameInstant(app.zone()).toLocalDateTime();
    }

    private static BigDecimal money(Map<String, Object> row, String key) {
        return BigDecimal.valueOf(Rows.dbl(row, key)).setScale(2, RoundingMode.HALF_UP);
    }

    private static String nvl(String s) { return s == null ? "-" : s; }
}
