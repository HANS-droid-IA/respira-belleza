package pe.respirabelleza.catalog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Compuesto del Composite: familia o categoría que contiene subcategorías y/o productos. */
public class CategoriaCatalogo implements ElementoCatalogo {

    private final Long id;
    private final String nombre;
    private final String tipo;            // FAMILIA | CATEGORIA
    private final List<ElementoCatalogo> hijos = new ArrayList<>();

    public CategoriaCatalogo(Long id, String nombre, String tipo) {
        this.id = id;
        this.nombre = nombre;
        this.tipo = tipo;
    }

    public void agregar(ElementoCatalogo e) { hijos.add(e); }

    public List<ElementoCatalogo> getHijos() { return Collections.unmodifiableList(hijos); }

    @Override public String getNombre() { return nombre; }

    @Override public int contarProductos() { return hijos.stream().mapToInt(ElementoCatalogo::contarProductos).sum(); }

    @Override public double stockTotal() { return hijos.stream().mapToDouble(ElementoCatalogo::stockTotal).sum(); }

    @Override public double valorInventario() {
        return Math.round(hijos.stream().mapToDouble(ElementoCatalogo::valorInventario).sum() * 100) / 100.0;
    }

    @Override
    public Map<String, Object> aNodo() {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("type", tipo);
        n.put("id", id);
        n.put("name", nombre);
        n.put("products", contarProductos());
        n.put("stock", stockTotal());
        n.put("value", valorInventario());
        n.put("children", hijos.stream().map(ElementoCatalogo::aNodo).toList());
        return n;
    }
}
