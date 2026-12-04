package pe.respirabelleza.report;

/** Agrupación temporal de un reporte (y su equivalente en date_trunc de PostgreSQL). */
public enum Agrupacion {
    DIA("day"), SEMANA("week"), MES("month"), NINGUNA(null);

    public final String pgTrunc;

    Agrupacion(String pgTrunc) { this.pgTrunc = pgTrunc; }
}
