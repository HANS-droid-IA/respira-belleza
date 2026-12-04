package pe.respirabelleza.inventory;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Body;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.Roles.Permission;
import pe.respirabelleza.security.AuthUser;

/**
 * Almacén con kardex: el stock nunca se edita directamente. Cada cambio es un
 * movimiento (entrada / salida / ajuste) registrado en la MISMA transacción
 * que actualiza el stock, con la fila bloqueada. Inventario 100 % auditable.
 */
@Service
public class InventoryService {

    private final InventoryRepository repo;
    private final DomainEvents events;

    public InventoryService(InventoryRepository repo, DomainEvents events) {
        this.repo = repo;
        this.events = events;
    }

    public List<Map<String, Object>> list(String q, boolean onlyLow) { return repo.list(q, onlyLow); }

    public Map<String, Object> stats() { return repo.stats(); }

    public List<Map<String, Object>> movements(Long productId) { return repo.movements(productId); }

    @Transactional
    public Map<String, Object> create(Body b, AuthUser actor) {
        b.require("sku", "name");
        String sku = b.str("sku", 40).toUpperCase();
        if (repo.skuExists(sku)) throw AppException.conflict("Ya existe un producto con ese SKU");
        double initial = Math.max(0, nz(b.num("stock")));
        long id = repo.insert(sku, b.str("name", 120),
                b.has("category") ? b.str("category", 60) : "General",
                b.has("unit") ? b.str("unit", 20) : "unidad",
                initial, Math.max(0, nz(b.num("min_stock"))), Math.max(0, nz(b.num("unit_cost"))),
                date(b.str("expiry_date")));
        if (initial > 0) repo.insertMovement(id, actor.id(), "entrada", initial, initial, "Stock inicial");
        events.publish("product.created", actor.id(), "AHOMproducto", id);
        return repo.findById(id);
    }

    public Map<String, Object> update(long id, Body b, AuthUser actor) {
        if (repo.findById(id) == null) throw AppException.notFound("Producto no encontrado");
        Map<String, Object> ch = new HashMap<>();
        if (b.has("name")) ch.put("name", b.str("name", 120));
        if (b.has("category")) ch.put("category", b.str("category", 60));
        if (b.has("unit")) ch.put("unit", b.str("unit", 20));
        if (b.present("min_stock")) ch.put("min_stock", Math.max(0, nz(b.num("min_stock"))));
        if (b.present("unit_cost")) ch.put("unit_cost", Math.max(0, nz(b.num("unit_cost"))));
        if (b.present("expiry_date")) ch.put("expiry_date", date(b.str("expiry_date")));
        if (b.present("active")) ch.put("active", Boolean.TRUE.equals(b.bool("active")));
        repo.update(id, ch);
        Map<String, Object> details = new HashMap<>();
        ch.forEach((k, v) -> details.put(k, v == null ? null : v.toString()));
        events.publish("product.updated", actor.id(), "AHOMproducto", id, details);
        return repo.findById(id);
    }

    /**
     * Registra un movimiento. Quien solo tiene {@code inventory:consume}
     * (enfermería, médicos) únicamente puede registrar salidas.
     *
     * @param type entrada | salida | ajuste (el ajuste fija el stock al valor indicado)
     */
    @Transactional
    public Map<String, Object> move(long productId, Body b, AuthUser actor) {
        String type = b.str("type");
        if (type == null || !List.of("entrada", "salida", "ajuste").contains(type)) {
            throw AppException.badRequest("Tipo de movimiento inválido");
        }
        if (!"salida".equals(type) && !actor.can(Permission.INVENTORY_MANAGE)) {
            throw AppException.forbidden("Solo puedes registrar salidas (consumo)");
        }
        Double qtyBox = b.num("quantity");
        double qty = qtyBox == null ? -1 : qtyBox;
        if (!"ajuste".equals(type) && qty <= 0) throw AppException.badRequest("La cantidad debe ser mayor a 0");
        if ("ajuste".equals(type) && qty < 0) throw AppException.badRequest("Cantidad de ajuste inválida");

        Map<String, Object> p = repo.findForUpdate(productId);
        if (p == null || !Rows.bool(p, "active")) throw AppException.notFound("Producto no encontrado");
        double stock = Rows.dbl(p, "stock");
        double after;
        switch (type) {
            case "entrada" -> after = stock + qty;
            case "salida" -> {
                if (qty > stock) {
                    throw AppException.badRequest("Stock insuficiente (disponible: " + fmt(stock) + " " + Rows.str(p, "unit") + ")");
                }
                after = stock - qty;
            }
            default -> {
                after = qty;
                if (after == stock) throw AppException.badRequest("El stock ya tiene ese valor; no hay nada que ajustar");
            }
        }
        after = Math.round(after * 100) / 100.0;
        repo.setStock(productId, after);
        repo.insertMovement(productId, actor.id(), type,
                "ajuste".equals(type) ? Math.abs(after - stock) : qty, after, b.str("reason", 200));

        boolean low = after <= Rows.dbl(p, "min_stock");
        events.publish("inventory.movement", actor.id(), "AHOMproducto", productId, Map.of("type", type, "qty", qty));
        if (low) events.publish("inventory.low_stock", null, "AHOMproducto", productId, Map.of("stock", after));

        Map<String, Object> out = new LinkedHashMap<>(repo.findById(productId));
        out.put("lowStock", low);
        return out;
    }

    private static double nz(Double d) { return d == null ? 0 : d; }

    private static String fmt(double d) { return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d); }

    private static LocalDate date(String s) {
        try {
            return s == null ? null : LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Fecha de vencimiento inválida");
        }
    }
}
