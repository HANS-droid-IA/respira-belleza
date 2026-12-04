package pe.respirabelleza.catalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import pe.respirabelleza.common.Rows;

/**
 * Arma el árbol Composite a partir de "AHOMcategoria" (familias → categorías) y
 * "AHOMproducto". Un producto con una categoría que no está en el árbol cae en "Otros".
 */
@Service
public class CatalogService {

    private final JdbcClient jdbc;

    public CatalogService(JdbcClient jdbc) { this.jdbc = jdbc; }

    public Map<String, Object> tree() {
        List<Map<String, Object>> cats = jdbc.sql("SELECT * FROM \"AHOMcategoria\" ORDER BY parent_id NULLS FIRST, name")
            .query(Rows.MAPPER).list();
        List<Map<String, Object>> products = jdbc.sql("""
                SELECT id, sku, name, category, unit, stock, unit_cost, sale_price, sellable
                FROM "AHOMproducto" WHERE active ORDER BY name""").query(Rows.MAPPER).list();

        CategoriaCatalogo raiz = new CategoriaCatalogo(null, "Catálogo Respira Belleza", "RAIZ");
        Map<Long, CategoriaCatalogo> familias = new LinkedHashMap<>();
        Map<String, CategoriaCatalogo> porNombre = new LinkedHashMap<>();
        for (Map<String, Object> c : cats) {
            Object parent = c.get("parent_id");
            CategoriaCatalogo nodo = new CategoriaCatalogo(Rows.id(c, "id"), Rows.str(c, "name"),
                    parent == null ? "FAMILIA" : "CATEGORIA");
            if (parent == null) {
                familias.put(Rows.id(c, "id"), nodo);
                raiz.agregar(nodo);
            } else {
                CategoriaCatalogo fam = familias.get(((Number) parent).longValue());
                (fam == null ? raiz : fam).agregar(nodo);
                porNombre.put(Rows.str(c, "name"), nodo);
            }
        }
        CategoriaCatalogo otros = null;
        for (Map<String, Object> p : products) {
            CategoriaCatalogo destino = porNombre.get(Rows.str(p, "category"));
            if (destino == null) {
                if (otros == null) {
                    otros = new CategoriaCatalogo(null, "Otros", "FAMILIA");
                    raiz.agregar(otros);
                }
                destino = otros;
            }
            destino.agregar(new ProductoCatalogo(p));
        }
        return raiz.aNodo();
    }
}
