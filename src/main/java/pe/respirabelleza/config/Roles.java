package pe.respirabelleza.config;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Roles, jerarquía y permisos (RBAC declarativo).
 *
 * <pre>
 *   5 Gerente  >  4 Administrador  >  3 Médico  >  2 Enfermera  >  1 Recepcionista | 1 Vendedor
 * </pre>
 *
 * El rol Vendedor y los permisos comerciales (ventas, tratamientos, reportes,
 * consulta de DNI) provienen de la fusión con el proyecto EstéticaPlus.
 *
 * Los permisos se declaran como datos (no como {@code if} dispersos): agregar
 * un rol o un permiso es modificar esta clase. Cada permiso se convierte en una
 * "authority" de Spring Security y los controladores lo exigen con
 * {@code @PreAuthorize("hasAuthority('...')")}.
 */
public final class Roles {

    private Roles() { }

    /** Catálogo de permisos del sistema. */
    public enum Permission {
        USERS_MANAGE("users:manage"),               // crear / editar / quitar usuarios
        RECOVERY_APPROVE("recovery:approve"),       // aprobar recuperaciones de contraseña
        ATTENDANCE_SELF("attendance:self"),         // marcar ingreso / salida propio
        ATTENDANCE_REPORT("attendance:report"),     // ver horas extra de todos
        ATTENDANCE_EDIT("attendance:edit"),         // corregir marcaciones
        PATIENTS_VIEW("patients:view"),
        PATIENTS_MANAGE("patients:manage"),
        RECORDS_VIEW("records:view"),               // ver historiales médicos
        RECORDS_CREATE("records:create"),           // subir historiales
        APPOINTMENTS_VIEW("appointments:view"),
        APPOINTMENTS_MANAGE("appointments:manage"), // crear / reprogramar / quitar citas
        APPOINTMENTS_STATUS("appointments:status"), // marcar atendida, etc.
        INVENTORY_VIEW("inventory:view"),
        INVENTORY_CONSUME("inventory:consume"),     // registrar salidas (consumo)
        INVENTORY_MANAGE("inventory:manage"),       // productos, entradas y ajustes
        AUDIT_VIEW("audit:view"),
        DASHBOARD_GLOBAL("dashboard:global"),
        /* ── Módulo comercial (EstéticaPlus) ── */
        SALES_CREATE("sales:create"),               // registrar ventas en el punto de venta
        SALES_MANAGE("sales:manage"),               // ver todas, verificar y anular ventas
        TREATMENTS_VIEW("treatments:view"),
        TREATMENTS_MANAGE("treatments:manage"),     // crear / editar / desactivar tratamientos
        REPORTS_VIEW("reports:view"),               // reportes comerciales y CSV
        IDENTITY_LOOKUP("identity:lookup"),         // autocompletar datos por DNI
        /* ── Biblioteca de documentos y presentaciones ── */
        DOCS_VIEW("docs:view"),                     // ver presentaciones del personal
        DOCS_MANAGE("docs:manage");                 // subir, publicar en la web y retirar

        public final String code;

        Permission(String code) { this.code = code; }
    }

    /** Roles con su nivel jerárquico y sus permisos. */
    public enum Role {
        GERENTE("gerente", 5, EnumSet.allOf(Permission.class)),

        /* El Administrador no ve historiales clínicos: mínimo privilegio y
           confidencialidad médica. Gestiona personal e inventario. */
        ADMINISTRADOR("administrador", 4, EnumSet.of(
                Permission.USERS_MANAGE, Permission.ATTENDANCE_SELF, Permission.ATTENDANCE_REPORT,
                Permission.ATTENDANCE_EDIT, Permission.PATIENTS_VIEW, Permission.APPOINTMENTS_VIEW,
                Permission.INVENTORY_VIEW, Permission.INVENTORY_CONSUME, Permission.INVENTORY_MANAGE,
                Permission.AUDIT_VIEW, Permission.DASHBOARD_GLOBAL, Permission.SALES_MANAGE,
                Permission.TREATMENTS_VIEW, Permission.TREATMENTS_MANAGE, Permission.REPORTS_VIEW,
                Permission.IDENTITY_LOOKUP, Permission.DOCS_VIEW, Permission.DOCS_MANAGE)),

        MEDICO("medico", 3, EnumSet.of(
                Permission.ATTENDANCE_SELF, Permission.PATIENTS_VIEW, Permission.PATIENTS_MANAGE,
                Permission.RECORDS_VIEW, Permission.RECORDS_CREATE, Permission.APPOINTMENTS_VIEW,
                Permission.APPOINTMENTS_STATUS, Permission.INVENTORY_VIEW, Permission.INVENTORY_CONSUME,
                Permission.TREATMENTS_VIEW, Permission.IDENTITY_LOOKUP, Permission.DOCS_VIEW, Permission.DOCS_MANAGE)),

        ENFERMERA("enfermera", 2, EnumSet.of(
                Permission.ATTENDANCE_SELF, Permission.PATIENTS_VIEW, Permission.RECORDS_VIEW,
                Permission.APPOINTMENTS_VIEW, Permission.INVENTORY_VIEW, Permission.INVENTORY_CONSUME,
                Permission.TREATMENTS_VIEW, Permission.DOCS_VIEW)),

        RECEPCIONISTA("recepcionista", 1, EnumSet.of(
                Permission.ATTENDANCE_SELF, Permission.PATIENTS_VIEW, Permission.PATIENTS_MANAGE,
                Permission.RECORDS_VIEW, Permission.APPOINTMENTS_VIEW, Permission.APPOINTMENTS_MANAGE,
                Permission.APPOINTMENTS_STATUS, Permission.TREATMENTS_VIEW, Permission.IDENTITY_LOOKUP, Permission.DOCS_VIEW)),

        /* Vendedor (EstéticaPlus): punto de venta. Ve solo sus propias ventas,
           consulta stock y clientes, pero no historiales clínicos. */
        VENDEDOR("vendedor", 1, EnumSet.of(
                Permission.ATTENDANCE_SELF, Permission.PATIENTS_VIEW, Permission.INVENTORY_VIEW,
                Permission.SALES_CREATE, Permission.TREATMENTS_VIEW, Permission.IDENTITY_LOOKUP, Permission.DOCS_VIEW));

        public final String code;
        public final int level;
        private final Set<String> permissions;

        Role(String code, int level, Set<Permission> perms) {
            this.code = code;
            this.level = level;
            Set<String> codes = new LinkedHashSet<>();
            for (Permission p : perms) codes.add(p.code);
            this.permissions = Collections.unmodifiableSet(codes);
        }

        public Set<String> permissions() { return permissions; }

        /** Busca un rol por su código ('gerente', 'medico'...). */
        public static Role of(String code) {
            return Arrays.stream(values()).filter(r -> r.code.equals(code)).findFirst().orElse(null);
        }
    }

    /** ¿El rol tiene el permiso? */
    public static boolean has(String roleCode, Permission p) {
        Role r = Role.of(roleCode);
        return r != null && r.permissions().contains(p.code);
    }

    /**
     * Regla de gestión de usuarios (actualizada: "asignar el rol de cualquier usuario").
     * <ul>
     *   <li><b>Gerente</b>: gestiona a CUALQUIER usuario, nuevo o antiguo, incluidos otros
     *       gerentes y administradores, y puede asignar cualquier rol.</li>
     *   <li><b>Administrador</b>: gestiona a todos excepto a los gerentes (incluye a otros
     *       administradores) y puede asignar cualquier rol menos el de gerente.</li>
     *   <li>Resto: solo a niveles estrictamente inferiores (en la práctica no tienen users:manage).</li>
     * </ul>
     * Las salvaguardas (no cambiarse el propio rol, no dejar la clínica sin gerente activo)
     * se aplican en {@code UserService}.
     */
    public static boolean canManage(String actorRole, String targetRole) {
        Role a = Role.of(actorRole);
        Role t = Role.of(targetRole);
        if (a == null || t == null) return false;
        if (a == Role.GERENTE) return true;
        if (a == Role.ADMINISTRADOR) return t != Role.GERENTE;
        return a.level > t.level;
    }
}
