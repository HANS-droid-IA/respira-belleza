package pe.respirabelleza.catalog;

import java.util.Map;

/**
 * PATRÓN COMPOSITE — Componente (portado de EstéticaPlus).
 *
 * <p><b>Problema:</b> el catálogo es un árbol (Estética › Dermocosmética › Producto).
 * Recorrerlo con condicionales "si es categoría… si es producto…" en cada consulta es frágil.
 *
 * <p><b>Solución:</b> familias/categorías (compuestos) y productos (hojas) comparten esta
 * interfaz; contar productos, sumar stock o valorizar se resuelve recursivamente.
 */
public interface ElementoCatalogo {
    String getNombre();
    int contarProductos();
    double stockTotal();
    double valorInventario();
    /** Representación JSON del nodo (y de sus hijos). */
    Map<String, Object> aNodo();
}
