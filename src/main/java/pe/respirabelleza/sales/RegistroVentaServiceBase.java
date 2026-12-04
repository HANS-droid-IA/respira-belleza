package pe.respirabelleza.sales;

import java.util.Map;

import pe.respirabelleza.security.AuthUser;

/** Componente concreto del Decorator: delega el proceso completo en la fachada. */
public class RegistroVentaServiceBase implements RegistroVentaService {

    private final VentaFacade ventaFacade;
    private final SalesRepository repo;

    public RegistroVentaServiceBase(VentaFacade ventaFacade, SalesRepository repo) {
        this.ventaFacade = ventaFacade;
        this.repo = repo;
    }

    @Override
    public Map<String, Object> registrar(VentaRequest request, AuthUser vendedor) {
        long id = ventaFacade.registrarVenta(request, vendedor.id());   // transacción confirmada aquí
        return repo.findFull(id);
    }
}
