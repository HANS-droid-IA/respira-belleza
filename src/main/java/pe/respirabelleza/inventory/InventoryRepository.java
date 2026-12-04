package pe.respirabelleza.inventory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/** Productos del almacén y su kardex (movimientos). */
@Repository
public class InventoryRepository {

    private final JdbcClient jdbc;

    public InventoryRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public Map<String, Object> findById(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMproducto\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    /** Lectura con bloqueo de fila: evita que dos movimientos simultáneos descuadren el stock. */
    public Map<String, Object> findForUpdate(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMproducto\" WHERE id = :id FOR UPDATE").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public boolean skuExists(String sku) {
        return jdbc.sql("SELECT count(*) FROM \"AHOMproducto\" WHERE upper(sku) = upper(:s)").param("s", sku)
            .query(Long.class).single() > 0;
    }

    public List<Map<String, Object>> list(String search, boolean onlyLow) {
        StringBuilder sql = new StringBuilder("""
                SELECT *, (stock <= min_stock) AS is_low,
                       (expiry_date IS NOT NULL AND expiry_date <= CURRENT_DATE + 30) AS expiring
                FROM "AHOMproducto" WHERE active""");
        Map<String, Object> p = new HashMap<>();
        if (search != null && !search.isBlank()) {
            sql.append(" AND (name ILIKE :q OR sku ILIKE :q OR category ILIKE :q)");
            p.put("q", "%" + search.trim() + "%");
        }
        if (onlyLow) sql.append(" AND stock <= min_stock");
        sql.append(" ORDER BY name");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    public Map<String, Object> stats() {
        return jdbc.sql("""
                SELECT count(*) AS products,
                       count(*) FILTER (WHERE stock <= min_stock) AS low_stock,
                       ROUND(COALESCE(SUM(stock * unit_cost), 0), 2) AS total_value
                FROM "AHOMproducto" WHERE active""")
            .query(Rows.MAPPER).single();
    }

    public long insert(String sku, String name, String category, String unit, double stock, double minStock,
                       double unitCost, LocalDate expiry) {
        return jdbc.sql("""
                INSERT INTO "AHOMproducto" (sku, name, category, unit, stock, min_stock, unit_cost, expiry_date)
                VALUES (:sku, :n, :c, :u, :s, :m, :uc, :e) RETURNING id""")
            .param("sku", sku).param("n", name).param("c", category).param("u", unit).param("s", stock)
            .param("m", minStock).param("uc", unitCost).param("e", expiry)
            .query(Long.class).single();
    }

    /** Actualización parcial con lista blanca (el stock NO se edita aquí: solo vía movimientos). */
    public void update(long id, Map<String, Object> changes) {
        List<String> allowed = List.of("name", "category", "unit", "min_stock", "unit_cost", "expiry_date", "active");
        List<String> sets = new ArrayList<>();
        Map<String, Object> p = new HashMap<>();
        changes.forEach((k, v) -> {
            if (allowed.contains(k)) { sets.add(k + " = :" + k); p.put(k, v); }
        });
        if (sets.isEmpty()) return;
        p.put("id", id);
        jdbc.sql("UPDATE \"AHOMproducto\" SET " + String.join(", ", sets) + " WHERE id = :id").params(p).update();
    }

    public void setStock(long id, double stock) {
        jdbc.sql("UPDATE \"AHOMproducto\" SET stock = :s WHERE id = :id").param("s", stock).param("id", id).update();
    }

    public void insertMovement(long productId, long userId, String type, double quantity, double stockAfter, String reason) {
        jdbc.sql("""
                INSERT INTO "AHOMmovimiento" (product_id, user_id, type, quantity, stock_after, reason)
                VALUES (:p, :u, :t, :q, :s, :r)""")
            .param("p", productId).param("u", userId).param("t", type).param("q", quantity)
            .param("s", stockAfter).param("r", reason).update();
    }

    public List<Map<String, Object>> movements(Long productId) {
        String base = """
                SELECT m.*, p.name AS product_name, p.unit, u.full_name AS user_name
                FROM "AHOMmovimiento" m
                JOIN "AHOMproducto" p ON p.id = m.product_id JOIN "AHOMcuenta" u ON u.id = m.user_id""";
        if (productId == null) {
            return jdbc.sql(base + " ORDER BY m.created_at DESC LIMIT 300").query(Rows.MAPPER).list();
        }
        return jdbc.sql(base + " WHERE m.product_id = :p ORDER BY m.created_at DESC LIMIT 300")
            .param("p", productId).query(Rows.MAPPER).list();
    }
}
