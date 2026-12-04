package pe.respirabelleza.catalog;

import java.util.LinkedHashMap;
import java.util.Map;

import pe.respirabelleza.common.Rows;

/** Hoja del Composite: un producto de "AHOMproducto". */
public class ProductoCatalogo implements ElementoCatalogo {

    private final Map<String, Object> p;

    public ProductoCatalogo(Map<String, Object> producto) { this.p = producto; }

    @Override public String getNombre() { return Rows.str(p, "name"); }

    @Override public int contarProductos() { return 1; }

    @Override public double stockTotal() { return Rows.dbl(p, "stock"); }

    @Override public double valorInventario() { return Rows.dbl(p, "stock") * Rows.dbl(p, "unit_cost"); }

    @Override
    public Map<String, Object> aNodo() {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("type", "PRODUCTO");
        n.put("id", Rows.id(p, "id"));
        n.put("sku", Rows.str(p, "sku"));
        n.put("name", getNombre());
        n.put("products", 1);
        n.put("stock", stockTotal());
        n.put("unit", Rows.str(p, "unit"));
        n.put("sale_price", Rows.dbl(p, "sale_price"));
        n.put("sellable", Rows.bool(p, "sellable"));
        n.put("value", Math.round(valorInventario() * 100) / 100.0);
        return n;
    }
}
