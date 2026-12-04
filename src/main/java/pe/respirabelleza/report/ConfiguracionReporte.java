package pe.respirabelleza.report;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import pe.respirabelleza.common.AppException;

/**
 * PATRÓN PROTOTYPE (clonación GoF) — portado de EstéticaPlus.
 *
 * <p><b>Problema:</b> cada reporte parte de una configuración base (título, agrupación,
 * columnas, rango por defecto). Crearla desde cero en cada solicitud duplica código y,
 * si se modificara un objeto compartido, una solicitud alteraría los filtros de otra.
 *
 * <p><b>Solución:</b> {@link PlantillasReporte} guarda prototipos ya configurados y entrega
 * CLONES profundos; cada solicitud ajusta su copia (fechas) sin tocar el original.
 */
public class ConfiguracionReporte implements Cloneable {

    private final String clave;
    private final String titulo;
    private final Agrupacion agrupacion;
    private final int diasPorDefecto;
    private List<String> columnas;
    private LocalDate desde;
    private LocalDate hasta;

    public ConfiguracionReporte(String clave, String titulo, Agrupacion agrupacion, int diasPorDefecto, List<String> columnas) {
        this.clave = clave;
        this.titulo = titulo;
        this.agrupacion = agrupacion;
        this.diasPorDefecto = diasPorDefecto;
        this.columnas = new ArrayList<>(columnas);
    }

    /** Copia profunda: la lista de columnas también se duplica. */
    public ConfiguracionReporte clonar() {
        try {
            ConfiguracionReporte copia = (ConfiguracionReporte) super.clone();
            copia.columnas = new ArrayList<>(this.columnas);
            return copia;
        } catch (CloneNotSupportedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Aplica el rango pedido o el rango por defecto de la plantilla. */
    public ConfiguracionReporte conRango(LocalDate desde, LocalDate hasta, LocalDate hoy) {
        LocalDate fin = hasta != null ? hasta : hoy;
        LocalDate inicio = desde != null ? desde : fin.minusDays(diasPorDefecto);
        if (inicio.isAfter(fin)) throw AppException.badRequest("La fecha inicial no puede ser posterior a la final");
        if (inicio.plusYears(2).isBefore(fin)) throw AppException.badRequest("El rango máximo de un reporte es de 2 años");
        this.desde = inicio;
        this.hasta = fin;
        return this;
    }

    public String getClave() { return clave; }
    public String getTitulo() { return titulo; }
    public Agrupacion getAgrupacion() { return agrupacion; }
    public int getDiasPorDefecto() { return diasPorDefecto; }
    public List<String> getColumnas() { return columnas; }
    public LocalDate getDesde() { return desde; }
    public LocalDate getHasta() { return hasta; }
}
