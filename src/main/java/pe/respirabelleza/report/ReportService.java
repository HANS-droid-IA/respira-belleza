package pe.respirabelleza.report;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.ClinicClock;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;

/**
 * Reportes comerciales y de agenda. Cada método pide a {@link PlantillasReporte} una
 * COPIA de su prototipo, la ajusta con el rango solicitado y ejecuta el SQL.
 */
@Service
public class ReportService {

    private final JdbcClient jdbc;
    private final PlantillasReporte plantillas;
    private final ClinicClock clock;
    private final AppProperties app;

    public ReportService(JdbcClient jdbc, PlantillasReporte plantillas, ClinicClock clock, AppProperties app) {
        this.jdbc = jdbc;
        this.plantillas = plantillas;
        this.clock = clock;
        this.app = app;
    }

    public Reporte ventasPorPeriodo(String agrupacion, String desde, String hasta) {
        Agrupacion a;
        try {
            a = Agrupacion.valueOf(agrupacion == null ? "DIA" : agrupacion.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw AppException.badRequest("Agrupación inválida: use DIA, SEMANA o MES");
        }
        ConfiguracionReporte cfg = plantillas.ventasPor(a).conRango(date(desde), date(hasta), clock.today());   // Prototype
        String fmt = switch (a) {
            case DIA -> "YYYY-MM-DD";
            case SEMANA -> "IYYY-\"S\"IW";
            default -> "YYYY-MM";
        };
        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT to_char(date_trunc('%s', v.sold_at AT TIME ZONE :tz), '%s') AS periodo,
                       count(*) AS cantidad_ventas, SUM(v.total) AS total
                FROM "AHOMventa" v
                WHERE v.status <> 'anulada' AND (v.sold_at AT TIME ZONE :tz)::date BETWEEN :d AND :h
                GROUP BY 1 ORDER BY 1""".formatted(a.pgTrunc, fmt))
            .param("tz", tz()).param("d", cfg.getDesde()).param("h", cfg.getHasta())
            .query(Rows.MAPPER).list();
        return of(cfg, rows);
    }

    public Reporte ventasPorVendedor(String desde, String hasta) {
        ConfiguracionReporte cfg = plantillas.obtener(PlantillasReporte.VENTAS_VENDEDOR).conRango(date(desde), date(hasta), clock.today());
        return of(cfg, jdbc.sql("""
                SELECT c.id AS vendedor_id, c.full_name AS vendedor, count(*) AS cantidad_ventas, SUM(v.total) AS total
                FROM "AHOMventa" v JOIN "AHOMcuenta" c ON c.id = v.seller_id
                WHERE v.status <> 'anulada' AND (v.sold_at AT TIME ZONE :tz)::date BETWEEN :d AND :h
                GROUP BY c.id, c.full_name ORDER BY total DESC""")
            .param("tz", tz()).param("d", cfg.getDesde()).param("h", cfg.getHasta()).query(Rows.MAPPER).list());
    }

    public Reporte productosMasVendidos(String desde, String hasta, int limite) {
        ConfiguracionReporte cfg = plantillas.obtener(PlantillasReporte.PRODUCTOS_TOP).conRango(date(desde), date(hasta), clock.today());
        return of(cfg, jdbc.sql("""
                SELECT p.id AS producto_id, p.sku, p.name AS producto, SUM(d.quantity) AS unidades, SUM(d.subtotal) AS ingresos
                FROM "AHOMdetalle" d
                JOIN "AHOMventa" v ON v.id = d.sale_id AND v.status <> 'anulada'
                JOIN "AHOMproducto" p ON p.id = d.product_id
                WHERE (v.sold_at AT TIME ZONE :tz)::date BETWEEN :d AND :h
                GROUP BY p.id, p.sku, p.name ORDER BY unidades DESC, ingresos DESC LIMIT :lim""")
            .param("tz", tz()).param("d", cfg.getDesde()).param("h", cfg.getHasta())
            .param("lim", Math.min(Math.max(limite, 1), 100)).query(Rows.MAPPER).list());
    }

    public Reporte citasPorEstado(String desde, String hasta) {
        ConfiguracionReporte cfg = plantillas.obtener(PlantillasReporte.CITAS).conRango(date(desde), date(hasta), clock.today());
        return of(cfg, jdbc.sql("""
                SELECT s.status AS estado, count(c.id) AS cantidad
                FROM (VALUES ('programada'), ('confirmada'), ('atendida'), ('cancelada'), ('no_asistio')) s(status)
                LEFT JOIN "AHOMcita" c ON c.status = s.status AND c.start_at::date BETWEEN :d AND :h
                GROUP BY s.status ORDER BY cantidad DESC""")
            .param("d", cfg.getDesde()).param("h", cfg.getHasta()).query(Rows.MAPPER).list());
    }

    public Reporte servicios(String desde, String hasta) {
        ConfiguracionReporte cfg = plantillas.obtener(PlantillasReporte.TRATAMIENTOS).conRango(date(desde), date(hasta), clock.today());
        return of(cfg, jdbc.sql("""
                SELECT c.service AS servicio, count(*) AS citas,
                       count(*) FILTER (WHERE c.status = 'atendida') AS atendidas,
                       COALESCE(SUM(t.price) FILTER (WHERE c.status = 'atendida'), 0) AS ingreso_estimado
                FROM "AHOMcita" c LEFT JOIN "AHOMtratamiento" t ON t.name = c.service
                WHERE c.start_at::date BETWEEN :d AND :h
                GROUP BY c.service ORDER BY citas DESC""")
            .param("d", cfg.getDesde()).param("h", cfg.getHasta()).query(Rows.MAPPER).list());
    }

    /** Inventario completo o solo stock bajo (no depende de fechas). */
    public Reporte inventario(boolean soloStockBajo) {
        LocalDate hoy = clock.today();
        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT sku, name AS producto, category AS categoria, stock, min_stock AS stock_minimo,
                       unit_cost AS costo, sale_price AS precio_venta, (stock <= min_stock) AS stock_bajo
                FROM "AHOMproducto" WHERE active""" + (soloStockBajo ? " AND stock <= min_stock" : "") + " ORDER BY name")
            .query(Rows.MAPPER).list();
        return new Reporte(soloStockBajo ? "Productos con stock bajo" : "Inventario", hoy, hoy,
                List.of("sku", "producto", "categoria", "stock", "stock_minimo", "costo", "precio_venta", "stock_bajo"), rows);
    }

    private static Reporte of(ConfiguracionReporte cfg, List<Map<String, Object>> rows) {
        return new Reporte(cfg.getTitulo(), cfg.getDesde(), cfg.getHasta(), cfg.getColumnas(), rows);
    }

    private String tz() { return app.zone().getId(); }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Fecha inválida: " + s, "VALIDATION");
        }
    }
}
