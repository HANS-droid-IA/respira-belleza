package pe.respirabelleza.sales;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;

/**
 * Patrón <b>Repository</b>: único punto de acceso SQL a "AHOMventa", "AHOMdetalle"
 * y a los movimientos de kardex que genera una venta.
 */
@Repository
public class SalesRepository {

    /** Columnas que devuelve una venta (mismas claves que usa la página web). */
    private static final String SALE_SELECT = """
            SELECT v.*, c.full_name AS seller_name, c.username AS seller_username,
                   p.full_name AS patient_name, p.dni AS patient_dni, p.email AS patient_email,
                   vb.full_name AS verified_by_name, xb.full_name AS voided_by_name,
                   (SELECT count(*) FROM "AHOMdetalle" d WHERE d.sale_id = v.id) AS items_count
            FROM "AHOMventa" v
            JOIN "AHOMcuenta" c ON c.id = v.seller_id
            LEFT JOIN "AHOMpaciente" p ON p.id = v.patient_id
            LEFT JOIN "AHOMcuenta" vb ON vb.id = v.verified_by
            LEFT JOIN "AHOMcuenta" xb ON xb.id = v.voided_by""";

    private final JdbcClient jdbc;
    private final AppProperties app;

    public SalesRepository(JdbcClient jdbc, AppProperties app) {
        this.jdbc = jdbc;
        this.app = app;
    }

    /* ─────────────── Productos (punto de venta) ─────────────── */

    /** Productos vendibles con stock, para el buscador del punto de venta. */
    public List<Map<String, Object>> sellableProducts(String q) {
        String sql = """
                SELECT id, sku, name, category, unit, stock, sale_price
                FROM "AHOMproducto" WHERE active AND sellable AND sale_price > 0""";
        if (q == null || q.isBlank()) {
            return jdbc.sql(sql + " ORDER BY name LIMIT 300").query(Rows.MAPPER).list();
        }
        return jdbc.sql(sql + " AND (name ILIKE :q OR sku ILIKE :q OR category ILIKE :q) ORDER BY name LIMIT 300")
            .param("q", "%" + q.trim() + "%").query(Rows.MAPPER).list();
    }

    /** Bloqueo pesimista de la fila (SELECT ... FOR UPDATE) mientras dura la transacción de la venta. */
    public Map<String, Object> lockProduct(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMproducto\" WHERE id = :id FOR UPDATE").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public void setStock(long productId, double stock) {
        jdbc.sql("UPDATE \"AHOMproducto\" SET stock = :s WHERE id = :id").param("s", stock).param("id", productId).update();
    }

    public void insertMovement(long productId, long userId, String type, double qty, double stockAfter,
                               String reason, long saleId) {
        jdbc.sql("""
                INSERT INTO "AHOMmovimiento" (product_id, user_id, type, quantity, stock_after, reason, sale_id)
                VALUES (:p, :u, :t, :q, :s, :r, :v)""")
            .param("p", productId).param("u", userId).param("t", type).param("q", qty)
            .param("s", stockAfter).param("r", reason).param("v", saleId).update();
    }

    /* ─────────────── Ventas ─────────────── */

    public boolean codeExists(String code) {
        return jdbc.sql("SELECT count(*) FROM \"AHOMventa\" WHERE code = :c").param("c", code).query(Long.class).single() > 0;
    }

    public long insertSale(String code, Long patientId, long sellerId, BigDecimal subtotal, BigDecimal discount,
                           BigDecimal tax, BigDecimal total) {
        return jdbc.sql("""
                INSERT INTO "AHOMventa" (code, patient_id, seller_id, subtotal, discount, tax, total)
                VALUES (:code, :pat, :sel, :sub, :dis, :tax, :tot) RETURNING id""")
            .param("code", code).param("pat", patientId).param("sel", sellerId).param("sub", subtotal)
            .param("dis", discount).param("tax", tax).param("tot", total)
            .query(Long.class).single();
    }

    public void insertDetail(long saleId, long productId, int qty, BigDecimal unitPrice, BigDecimal subtotal) {
        jdbc.sql("""
                INSERT INTO "AHOMdetalle" (sale_id, product_id, quantity, unit_price, subtotal)
                VALUES (:s, :p, :q, :u, :t)""")
            .param("s", saleId).param("p", productId).param("q", qty).param("u", unitPrice).param("t", subtotal)
            .update();
    }

    public Map<String, Object> findById(long id) {
        return jdbc.sql(SALE_SELECT + " WHERE v.id = :id").param("id", id).query(Rows.MAPPER).optional().orElse(null);
    }

    /** Venta con sus líneas en {@code items}. */
    public Map<String, Object> findFull(long id) {
        Map<String, Object> sale = findById(id);
        if (sale == null) return null;
        sale.put("items", details(id));
        return sale;
    }

    public List<Map<String, Object>> details(long saleId) {
        return jdbc.sql("""
                SELECT d.*, p.sku, p.name AS product_name, p.unit
                FROM "AHOMdetalle" d JOIN "AHOMproducto" p ON p.id = d.product_id
                WHERE d.sale_id = :s ORDER BY d.id""")
            .param("s", saleId).query(Rows.MAPPER).list();
    }

    /** Búsqueda con filtros opcionales (fechas en hora de la clínica). */
    public List<Map<String, Object>> search(LocalDate from, LocalDate to, String status, Long sellerId, String q) {
        StringBuilder sql = new StringBuilder(SALE_SELECT).append(" WHERE TRUE");
        Map<String, Object> p = new HashMap<>();
        p.put("tz", app.zone().getId());
        if (from != null) { sql.append(" AND (v.sold_at AT TIME ZONE :tz)::date >= :f"); p.put("f", from); }
        if (to != null) { sql.append(" AND (v.sold_at AT TIME ZONE :tz)::date <= :t"); p.put("t", to); }
        if (status != null) { sql.append(" AND v.status = :st"); p.put("st", status); }
        if (sellerId != null) { sql.append(" AND v.seller_id = :sel"); p.put("sel", sellerId); }
        if (q != null && !q.isBlank()) {
            sql.append(" AND (v.code ILIKE :q OR p.full_name ILIKE :q OR p.dni ILIKE :q OR c.full_name ILIKE :q)");
            p.put("q", "%" + q.trim() + "%");
        }
        sql.append(" ORDER BY v.sold_at DESC LIMIT 500");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    public void markVerified(long id, long userId) {
        jdbc.sql("UPDATE \"AHOMventa\" SET status = 'verificada', verified_by = :u, verified_at = now() WHERE id = :id")
            .param("u", userId).param("id", id).update();
    }

    public void markVoided(long id, long userId, String reason) {
        jdbc.sql("""
                UPDATE "AHOMventa" SET status = 'anulada', voided_by = :u, voided_at = now(), void_reason = :r
                WHERE id = :id""")
            .param("u", userId).param("r", reason).param("id", id).update();
    }

    /** Lectura con bloqueo de la cabecera (evita doble anulación simultánea). */
    public Map<String, Object> lockSale(long id) {
        return jdbc.sql("SELECT * FROM \"AHOMventa\" WHERE id = :id FOR UPDATE").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    public Map<String, Object> patient(long id) {
        return jdbc.sql("SELECT id, dni, full_name, email FROM \"AHOMpaciente\" WHERE id = :id").param("id", id)
            .query(Rows.MAPPER).optional().orElse(null);
    }

    /** Indicadores para el panel de inicio. */
    public Map<String, Object> stats(Long sellerId) {
        String where = sellerId == null ? "" : " AND seller_id = :sel";
        var spec = jdbc.sql("""
                SELECT COALESCE(SUM(total) FILTER (WHERE (sold_at AT TIME ZONE :tz)::date = :d), 0) AS today_total,
                       count(*) FILTER (WHERE (sold_at AT TIME ZONE :tz)::date = :d) AS today_count,
                       COALESCE(SUM(total) FILTER (WHERE (sold_at AT TIME ZONE :tz)::date >= :m), 0) AS month_total,
                       count(*) FILTER (WHERE status = 'registrada') AS pending
                FROM "AHOMventa" WHERE status <> 'anulada'""" + where)
            .param("tz", app.zone().getId())
            .param("d", LocalDate.now(app.zone())).param("m", LocalDate.now(app.zone()).withDayOfMonth(1));
        if (sellerId != null) spec = spec.param("sel", sellerId);
        return spec.query(Rows.MAPPER).single();
    }
}
