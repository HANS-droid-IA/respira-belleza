package pe.respirabelleza.dashboard;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import pe.respirabelleza.attendance.AttendanceService;
import pe.respirabelleza.common.ClinicClock;
import pe.respirabelleza.config.Roles.Permission;
import pe.respirabelleza.inventory.InventoryService;
import pe.respirabelleza.security.AuthUser;

/**
 * Indicadores del panel de inicio, adaptados a los permisos de cada rol.
 *
 * <p>Patrón <b>Facade</b>: reúne datos de varios módulos en una sola llamada
 * para que el frontend no tenga que orquestar múltiples peticiones.
 */
@Service
public class DashboardService {

    private final JdbcClient jdbc;
    private final AttendanceService attendance;
    private final InventoryService inventory;
    private final ClinicClock clock;
    private final pe.respirabelleza.sales.SalesService sales;

    public DashboardService(JdbcClient jdbc, AttendanceService attendance, InventoryService inventory, ClinicClock clock,
                            pe.respirabelleza.sales.SalesService sales) {
        this.jdbc = jdbc;
        this.attendance = attendance;
        this.inventory = inventory;
        this.clock = clock;
        this.sales = sales;
    }

    public Map<String, Object> summary(AuthUser me) {
        LocalDate today = clock.today();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("today", today.toString());
        out.put("attendance", attendance.status(me.id()));

        if (me.can(Permission.APPOINTMENTS_VIEW)) {
            String sql = """
                    SELECT count(*) FROM "AHOMcita"
                    WHERE start_at >= :d AND start_at < :n AND status <> 'cancelada'""";
            var spec = jdbc.sql(me.isDoctor() ? sql + " AND doctor_id = :doc" : sql)
                    .param("d", today.atStartOfDay()).param("n", today.plusDays(1).atStartOfDay());
            if (me.isDoctor()) spec = spec.param("doc", me.id());
            out.put("appointmentsToday", spec.query(Long.class).single());
        }
        if (me.can(Permission.PATIENTS_VIEW)) {
            out.put("patients", count("SELECT count(*) FROM \"AHOMpaciente\""));
        }
        if (me.can(Permission.INVENTORY_VIEW)) {
            out.put("inventory", inventory.stats());
        }
        if (me.can(Permission.DASHBOARD_GLOBAL)) {
            out.put("staffActive", count("SELECT count(*) FROM \"AHOMcuenta\" WHERE active"));
            out.put("staffWorkingNow", count("SELECT count(DISTINCT user_id) FROM \"AHOMasistencia\" WHERE check_out IS NULL"));
            out.put("lockedAccounts", count("SELECT count(*) FROM \"AHOMcuenta\" WHERE locked_at IS NOT NULL AND active"));
            out.put("overtimeMonth", jdbc.sql("""
                    SELECT ROUND(COALESCE(SUM(overtime_hours), 0), 2) FROM "AHOMasistencia" WHERE work_date >= :f""")
                .param("f", today.withDayOfMonth(1)).query(Double.class).single());
        }
        if (me.can(Permission.SALES_CREATE) || me.can(Permission.SALES_MANAGE)) {
            out.put("sales", sales.stats(me));                    // módulo comercial (EstéticaPlus)
        }
        if (me.can(Permission.RECOVERY_APPROVE)) {
            out.put("pendingRecoveries", count("SELECT count(*) FROM \"AHOMrecuperacion\" WHERE status = 'pendiente'"));
        }
        return out;
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }
}
