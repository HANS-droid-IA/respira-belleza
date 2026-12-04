package pe.respirabelleza.sales;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;

/**
 * Solicitud de venta: SOLO productos y cantidades. El precio nunca viaja desde el
 * navegador: se lee de "AHOMproducto" dentro de la transacción (no manipulable).
 *
 * @param patientId cliente/paciente (opcional = "Cliente general")
 * @param items     líneas solicitadas
 */
public record VentaRequest(Long patientId, List<Item> items) {

    public record Item(long productId, int quantity) { }

    public static final int MAX_LINEAS = 50;

    /** Convierte el JSON {patient_id, items:[{product_id, quantity}]} validando tipos. */
    public static VentaRequest from(Map<String, Object> json) {
        Body b = Body.of(json);
        Object raw = json == null ? null : json.get("items");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw AppException.badRequest("La venta debe tener al menos un producto", "VALIDATION");
        }
        if (list.size() > MAX_LINEAS) {
            throw AppException.badRequest("Máximo " + MAX_LINEAS + " líneas por venta", "VALIDATION");
        }
        List<Item> items = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) throw AppException.badRequest("Línea de venta inválida", "VALIDATION");
            @SuppressWarnings("unchecked")
            Body line = Body.of((Map<String, ?>) m);
            Long pid = line.id("product_id");
            Double qty = line.num("quantity");
            if (pid == null || qty == null || qty <= 0 || qty != Math.floor(qty) || qty > 10_000) {
                throw AppException.badRequest("Cada línea necesita un producto y una cantidad entera mayor que cero", "VALIDATION");
            }
            items.add(new Item(pid, qty.intValue()));
        }
        return new VentaRequest(b.id("patient_id"), items);
    }
}
