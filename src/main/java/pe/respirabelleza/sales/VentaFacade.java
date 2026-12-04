package pe.respirabelleza.sales;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.common.AppException;
import pe.respirabelleza.common.Rows;
import pe.respirabelleza.config.AppProperties;

/**
 * PATRÓN FACADE — portado de EstéticaPlus.
 *
 * <p><b>Problema:</b> registrar una venta exige coordinar varios subsistemas: cliente,
 * productos, bloqueo de stock, cálculo de precios/impuestos, cabecera y detalle de la
 * venta, y kardex. Si el controlador hiciera todo, quedaría acoplado a todo eso y la
 * transacción sería difícil de controlar.
 *
 * <p><b>Solución:</b> una sola operación, {@link #registrarVenta}, que ejecuta todos los
 * pasos en UNA transacción (todo o nada).
 */
@Component
public class VentaFacade {

    private static final DateTimeFormatter FMT_CODIGO = DateTimeFormatter.ofPattern("yyMMdd");

    private final SalesRepository repo;
    private final ObjectProvider<BorradorVenta> borradores;
    private final AppProperties app;

    public VentaFacade(SalesRepository repo, ObjectProvider<BorradorVenta> borradores, AppProperties app) {
        this.repo = repo;
        this.borradores = borradores;
        this.app = app;
    }

    /** @return id de la venta registrada */
    @Transactional
    public long registrarVenta(VentaRequest request, long vendedorId) {
        // 0. Cliente opcional
        if (request.patientId() != null && repo.patient(request.patientId()) == null) {
            throw AppException.notFound("El cliente/paciente seleccionado no existe");
        }

        // 1. Consolidar cantidades por producto (orden por id: evita interbloqueos entre ventas)
        Map<Long, Integer> cantidades = new TreeMap<>();
        request.items().forEach(i -> cantidades.merge(i.productId(), i.quantity(), Math::addExact));

        // 2. Validar con bloqueo pesimista; precio vigente desde PostgreSQL (Prototype: borrador propio)
        BorradorVenta borrador = borradores.getObject();
        cantidades.forEach((productoId, cantidad) -> {
            Map<String, Object> p = repo.lockProduct(productoId);
            if (p == null) throw AppException.notFound("Producto " + productoId + " no encontrado");
            String nombre = Rows.str(p, "name");
            if (!Rows.bool(p, "active") || !Rows.bool(p, "sellable") || Rows.dbl(p, "sale_price") <= 0) {
                throw AppException.badRequest("El producto '" + nombre + "' no está disponible para la venta");
            }
            if (Rows.dbl(p, "stock") < cantidad) {
                throw AppException.conflict("Stock insuficiente para '" + nombre + "': disponible "
                        + fmt(Rows.dbl(p, "stock")) + ", solicitado " + cantidad);
            }
            borrador.agregar(p, cantidad);
        });

        // 3. Cabecera + detalle
        String codigo = generarCodigo();
        long ventaId = repo.insertSale(codigo, request.patientId(), vendedorId, borrador.subtotal(),
                borrador.descuento(), borrador.impuesto(), borrador.total());
        borrador.getLineas().forEach(l ->
                repo.insertDetail(ventaId, l.productId(), l.cantidad(), l.precioUnitario(), l.subtotal()));

        // 4. Descontar inventario y dejar rastro en el kardex (misma transacción)
        borrador.getLineas().forEach(l -> {
            double nuevo = l.stockAntes() - l.cantidad();
            repo.setStock(l.productId(), nuevo);
            repo.insertMovement(l.productId(), vendedorId, "salida", l.cantidad(), nuevo, "Venta " + codigo, ventaId);
        });
        return ventaId;
    }

    private String generarCodigo() {
        String codigo;
        do {
            codigo = "V" + LocalDate.now(app.zone()).format(FMT_CODIGO) + "-"
                    + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        } while (repo.codeExists(codigo));
        return codigo;
    }

    private static String fmt(double d) {
        return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
    }
}
