package pe.respirabelleza.common;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.RowMapper;

/**
 * Convierte filas de PostgreSQL en mapas listos para JSON con un formato
 * estable para el frontend:
 * <ul>
 *   <li>{@code timestamptz} → ISO-8601 UTC ({@code 2026-11-19T15:30:00Z})</li>
 *   <li>{@code timestamp} (agenda) → hora local {@code 2026-11-19T10:00}</li>
 *   <li>{@code date} → {@code 2026-11-19}</li>
 *   <li>{@code numeric} → número decimal</li>
 * </ul>
 * Las claves conservan el nombre de la columna (snake_case), que es lo que
 * espera el frontend.
 */
public final class Rows {

    private static final DateTimeFormatter LOCAL_MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    /** RowMapper reutilizable: {@code jdbc.sql(...).query(Rows.MAPPER).list()}. */
    public static final RowMapper<Map<String, Object>> MAPPER = Rows::map;

    private Rows() { }

    public static Map<String, Object> map(ResultSet rs, int rowNum) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 1; i <= md.getColumnCount(); i++) {
            String type = md.getColumnTypeName(i).toLowerCase();
            Object value = switch (type) {
                case "timestamptz" -> {
                    OffsetDateTime t = rs.getObject(i, OffsetDateTime.class);
                    yield t == null ? null : t.toInstant().truncatedTo(ChronoUnit.MILLIS).toString();
                }
                case "timestamp" -> {
                    LocalDateTime t = rs.getObject(i, LocalDateTime.class);
                    yield t == null ? null : t.format(LOCAL_MINUTES);
                }
                case "date" -> {
                    LocalDate d = rs.getObject(i, LocalDate.class);
                    yield d == null ? null : d.toString();
                }
                case "numeric" -> {
                    BigDecimal b = rs.getBigDecimal(i);
                    yield b == null ? null : b.doubleValue();
                }
                default -> rs.getObject(i);
            };
            row.put(md.getColumnLabel(i), value);
        }
        return row;
    }

    /* ── Lectores tipados para usar los mapas dentro de los servicios ── */

    public static long id(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    public static double dbl(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? 0 : ((Number) v).doubleValue();
    }

    public static String str(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? null : v.toString();
    }

    public static boolean bool(Map<String, Object> row, String key) {
        return Boolean.TRUE.equals(row.get(key));
    }
}
