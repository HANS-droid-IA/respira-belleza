package pe.respirabelleza.docs;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pe.respirabelleza.common.Rows;

/** Patrón Repository de "AHOMdocumento". */
@Repository
public class DocumentRepository {

    private static final String SELECT = """
            SELECT d.id, d.title, d.description, d.category, d.audience, d.file_name, d.file_mime, d.file_kind,
                   d.file_size, d.slide_count, d.outline, d.has_preview, d.active, d.created_at,
                   c.full_name AS uploaded_by_name
            FROM "AHOMdocumento" d LEFT JOIN "AHOMcuenta" c ON c.id = d.uploaded_by""";

    private final JdbcClient jdbc;

    public DocumentRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public List<Map<String, Object>> list(String q, String category, String kind, boolean onlyPublic) {
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE d.active");
        Map<String, Object> p = new HashMap<>();
        if (onlyPublic) sql.append(" AND d.audience = 'publico'");
        if (q != null && !q.isBlank()) {
            sql.append(" AND (d.title ILIKE :q OR d.description ILIKE :q OR d.outline ILIKE :q OR d.file_name ILIKE :q)");
            p.put("q", "%" + q.trim() + "%");
        }
        if (category != null && !category.isBlank()) { sql.append(" AND d.category = :c"); p.put("c", category); }
        if (kind != null && !kind.isBlank()) { sql.append(" AND d.file_kind = :k"); p.put("k", kind); }
        sql.append(" ORDER BY (d.file_kind = 'ppt') DESC, d.created_at DESC LIMIT 300");
        return jdbc.sql(sql.toString()).params(p).query(Rows.MAPPER).list();
    }

    public List<String> categories(boolean onlyPublic) {
        return jdbc.sql("SELECT DISTINCT category FROM \"AHOMdocumento\" WHERE active"
                + (onlyPublic ? " AND audience = 'publico'" : "") + " ORDER BY 1").query(String.class).list();
    }

    public Map<String, Object> find(long id) {
        return jdbc.sql("SELECT d.*, c.full_name AS uploaded_by_name FROM \"AHOMdocumento\" d "
                + "LEFT JOIN \"AHOMcuenta\" c ON c.id = d.uploaded_by WHERE d.id = :id")
            .param("id", id).query(Rows.MAPPER).optional().orElse(null);
    }

    public long insert(String title, String description, String category, String audience, String path, String name,
                       String mime, String kind, long size, Integer slides, String outline, boolean preview, Long by) {
        return jdbc.sql("""
                INSERT INTO "AHOMdocumento" (title, description, category, audience, file_path, file_name, file_mime,
                                             file_kind, file_size, slide_count, outline, has_preview, uploaded_by)
                VALUES (:t, :d, :c, :a, :fp, :fn, :fm, :k, :s, :sc, :o, :hp, :by) RETURNING id""")
            .param("t", title).param("d", description).param("c", category).param("a", audience).param("fp", path)
            .param("fn", name).param("fm", mime).param("k", kind).param("s", size).param("sc", slides).param("o", outline)
            .param("hp", preview).param("by", by).query(Long.class).single();
    }

    public void update(long id, Map<String, Object> changes) {
        if (changes.isEmpty()) return;
        StringBuilder sql = new StringBuilder("UPDATE \"AHOMdocumento\" SET ");
        Map<String, Object> p = new HashMap<>(changes);
        String sep = "";
        for (String k : changes.keySet()) {
            if (!List.of("title", "description", "category", "audience", "active").contains(k)) throw new IllegalArgumentException(k);
            sql.append(sep).append(k).append(" = :").append(k);
            sep = ", ";
        }
        p.put("id", id);
        jdbc.sql(sql.append(" WHERE id = :id").toString()).params(p).update();
    }

    public long count() { return jdbc.sql("SELECT count(*) FROM \"AHOMdocumento\"").query(Long.class).single(); }
}
