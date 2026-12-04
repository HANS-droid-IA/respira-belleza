package pe.respirabelleza.report;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import pe.respirabelleza.common.AppException;

/** Registro de prototipos de reportes: SIEMPRE devuelve una copia independiente. */
@Component
public class PlantillasReporte {

    public static final String VENTAS_DIA = "VENTAS_DIA";
    public static final String VENTAS_SEMANA = "VENTAS_SEMANA";
    public static final String VENTAS_MES = "VENTAS_MES";
    public static final String VENTAS_VENDEDOR = "VENTAS_VENDEDOR";
    public static final String PRODUCTOS_TOP = "PRODUCTOS_TOP";
    public static final String CITAS = "CITAS";
    public static final String TRATAMIENTOS = "TRATAMIENTOS";

    private final Map<String, ConfiguracionReporte> prototipos = Map.of(
            VENTAS_DIA, new ConfiguracionReporte(VENTAS_DIA, "Ventas por día", Agrupacion.DIA, 30,
                    List.of("periodo", "cantidad_ventas", "total")),
            VENTAS_SEMANA, new ConfiguracionReporte(VENTAS_SEMANA, "Ventas por semana", Agrupacion.SEMANA, 84,
                    List.of("periodo", "cantidad_ventas", "total")),
            VENTAS_MES, new ConfiguracionReporte(VENTAS_MES, "Ventas por mes", Agrupacion.MES, 365,
                    List.of("periodo", "cantidad_ventas", "total")),
            VENTAS_VENDEDOR, new ConfiguracionReporte(VENTAS_VENDEDOR, "Ventas por vendedor", Agrupacion.NINGUNA, 30,
                    List.of("vendedor_id", "vendedor", "cantidad_ventas", "total")),
            PRODUCTOS_TOP, new ConfiguracionReporte(PRODUCTOS_TOP, "Productos más vendidos", Agrupacion.NINGUNA, 30,
                    List.of("producto_id", "sku", "producto", "unidades", "ingresos")),
            CITAS, new ConfiguracionReporte(CITAS, "Citas por estado", Agrupacion.NINGUNA, 30,
                    List.of("estado", "cantidad")),
            TRATAMIENTOS, new ConfiguracionReporte(TRATAMIENTOS, "Servicios más solicitados", Agrupacion.NINGUNA, 90,
                    List.of("servicio", "citas", "atendidas", "ingreso_estimado")));

    public ConfiguracionReporte obtener(String clave) {
        ConfiguracionReporte prototipo = prototipos.get(clave);
        if (prototipo == null) throw new IllegalArgumentException("Plantilla de reporte desconocida: " + clave);
        return prototipo.clonar();
    }

    public ConfiguracionReporte ventasPor(Agrupacion agrupacion) {
        return switch (agrupacion) {
            case DIA -> obtener(VENTAS_DIA);
            case SEMANA -> obtener(VENTAS_SEMANA);
            case MES -> obtener(VENTAS_MES);
            case NINGUNA -> throw AppException.badRequest("Seleccione DIA, SEMANA o MES");
        };
    }
}
