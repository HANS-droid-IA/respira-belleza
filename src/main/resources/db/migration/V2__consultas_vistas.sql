-- =============================================================================
--  RESPIRA BELLEZA · Base "AHOMcuenta" · V2 · Consultas SQL listas (vistas)
-- -----------------------------------------------------------------------------
--  Nomenclatura: "AHOMv_<consulta>"  (v = vista).
--  Uso en pgAdmin:  SELECT * FROM "AHOMv_citas_hoy";
--  Las fechas usan la hora de Lima para que "hoy" coincida con la página web.
-- =============================================================================

-- 1. Agenda de hoy (lo mismo que muestra la vista Día de la web) -------------
CREATE VIEW "AHOMv_citas_hoy" AS
SELECT c.id, to_char(c.start_at, 'HH24:MI') AS hora_inicio, to_char(c.end_at, 'HH24:MI') AS hora_fin,
       p.full_name AS paciente, p.dni, m.full_name AS medico, c.service AS servicio, c.status AS estado
FROM "AHOMcita" c
JOIN "AHOMpaciente" p ON p.id = c.patient_id
JOIN "AHOMcuenta" m ON m.id = c.doctor_id
WHERE c.start_at::date = (now() AT TIME ZONE 'America/Lima')::date
ORDER BY c.start_at, m.full_name;
COMMENT ON VIEW "AHOMv_citas_hoy" IS 'Citas del día con paciente, médico y estado';

-- 2. Carga de la agenda de los próximos 7 días por médico ---------------------
CREATE VIEW "AHOMv_agenda_semana" AS
SELECT c.start_at::date AS fecha, m.full_name AS medico,
       count(*) FILTER (WHERE c.status IN ('programada', 'confirmada')) AS citas_activas,
       count(*) FILTER (WHERE c.status = 'confirmada') AS confirmadas,
       count(*) FILTER (WHERE c.status = 'cancelada') AS canceladas
FROM "AHOMcita" c JOIN "AHOMcuenta" m ON m.id = c.doctor_id
WHERE c.start_at::date BETWEEN (now() AT TIME ZONE 'America/Lima')::date
                           AND (now() AT TIME ZONE 'America/Lima')::date + 6
GROUP BY 1, 2
ORDER BY 1, 2;
COMMENT ON VIEW "AHOMv_agenda_semana" IS 'Citas por médico y día para la próxima semana';

-- 3. Productividad de cada médico en los últimos 30 días ----------------------
CREATE VIEW "AHOMv_productividad_medico" AS
SELECT m.full_name AS medico,
       count(*) AS citas,
       count(*) FILTER (WHERE c.status = 'atendida')   AS atendidas,
       count(*) FILTER (WHERE c.status = 'no_asistio') AS no_asistio,
       count(*) FILTER (WHERE c.status = 'cancelada')  AS canceladas,
       round(100.0 * count(*) FILTER (WHERE c.status = 'atendida') / NULLIF(count(*), 0), 1) AS porcentaje_atencion
FROM "AHOMcita" c JOIN "AHOMcuenta" m ON m.id = c.doctor_id
WHERE c.start_at >= (now() AT TIME ZONE 'America/Lima') - INTERVAL '30 days'
  AND c.start_at <  (now() AT TIME ZONE 'America/Lima')
GROUP BY m.full_name
ORDER BY atendidas DESC;
COMMENT ON VIEW "AHOMv_productividad_medico" IS 'Citas atendidas, inasistencias y cancelaciones por médico (30 días)';

-- 4. Servicios más solicitados ------------------------------------------------
CREATE VIEW "AHOMv_servicios_ranking" AS
SELECT c.service AS servicio, count(*) AS total_citas,
       count(*) FILTER (WHERE c.status = 'atendida') AS atendidas
FROM "AHOMcita" c
GROUP BY c.service
ORDER BY total_citas DESC;
COMMENT ON VIEW "AHOMv_servicios_ranking" IS 'Ranking de servicios por número de citas';

-- 5. Resumen de pacientes: consultas, última visita y próxima cita ------------
CREATE VIEW "AHOMv_pacientes_resumen" AS
SELECT p.id, p.dni, p.full_name AS paciente, p.phone AS telefono, p.allergies AS alergias,
       (SELECT count(*) FROM "AHOMconsulta" h WHERE h.patient_id = p.id) AS consultas,
       (SELECT max(c.start_at) FROM "AHOMcita" c WHERE c.patient_id = p.id AND c.status = 'atendida') AS ultima_visita,
       (SELECT min(c.start_at) FROM "AHOMcita" c WHERE c.patient_id = p.id
           AND c.status IN ('programada', 'confirmada') AND c.start_at >= (now() AT TIME ZONE 'America/Lima')) AS proxima_cita
FROM "AHOMpaciente" p
ORDER BY p.full_name;
COMMENT ON VIEW "AHOMv_pacientes_resumen" IS 'Pacientes con número de consultas, última visita y próxima cita';

-- 6. Productos con stock bajo (alerta del almacén) ----------------------------
CREATE VIEW "AHOMv_stock_bajo" AS
SELECT sku, name AS producto, category AS categoria, stock, min_stock AS stock_minimo,
       (min_stock - stock) AS faltante,
       round(GREATEST(min_stock * 2 - stock, 0) * unit_cost, 2) AS costo_reposicion_sugerida
FROM "AHOMproducto"
WHERE active AND stock <= min_stock
ORDER BY faltante DESC, producto;
COMMENT ON VIEW "AHOMv_stock_bajo" IS 'Productos en o bajo el stock mínimo, con costo para reponer al doble del mínimo';

-- 7. Productos por vencer en 60 días ------------------------------------------
CREATE VIEW "AHOMv_productos_por_vencer" AS
SELECT sku, name AS producto, category AS categoria, stock, expiry_date AS vence,
       expiry_date - (now() AT TIME ZONE 'America/Lima')::date AS dias_restantes
FROM "AHOMproducto"
WHERE active AND expiry_date IS NOT NULL
  AND expiry_date <= (now() AT TIME ZONE 'America/Lima')::date + 60
ORDER BY expiry_date;
COMMENT ON VIEW "AHOMv_productos_por_vencer" IS 'Productos que vencen en los próximos 60 días';

-- 8. Inventario valorizado por categoría ---------------------------------------
CREATE VIEW "AHOMv_inventario_por_categoria" AS
SELECT category AS categoria, count(*) AS productos, sum(stock) AS unidades,
       round(sum(stock * unit_cost), 2) AS valor_soles,
       count(*) FILTER (WHERE stock <= min_stock) AS con_stock_bajo
FROM "AHOMproducto"
WHERE active
GROUP BY category
ORDER BY valor_soles DESC;
COMMENT ON VIEW "AHOMv_inventario_por_categoria" IS 'Cantidad, unidades y valor del almacén por categoría';

-- 9. Kardex legible -----------------------------------------------------------
CREATE VIEW "AHOMv_kardex" AS
SELECT mv.created_at AT TIME ZONE 'America/Lima' AS fecha, pr.sku, pr.name AS producto, mv.type AS tipo,
       mv.quantity AS cantidad, mv.stock_after AS stock_resultante, cu.full_name AS usuario, mv.reason AS motivo
FROM "AHOMmovimiento" mv
JOIN "AHOMproducto" pr ON pr.id = mv.product_id
JOIN "AHOMcuenta" cu ON cu.id = mv.user_id
ORDER BY mv.created_at DESC;
COMMENT ON VIEW "AHOMv_kardex" IS 'Movimientos de inventario con producto y responsable';

-- 10. Horas trabajadas y horas extra del mes en curso -------------------------
CREATE VIEW "AHOMv_horas_extra_mes" AS
SELECT cu.full_name AS trabajador, r.label AS rol, cu.shift_hours AS jornada,
       count(a.id) AS dias_trabajados,
       coalesce(sum(a.worked_hours), 0) AS horas_trabajadas,
       coalesce(sum(a.overtime_hours), 0) AS horas_extra
FROM "AHOMcuenta" cu
JOIN "AHOMrol" r ON r.id = cu.role_id
LEFT JOIN "AHOMasistencia" a ON a.user_id = cu.id AND a.check_out IS NOT NULL
     AND a.work_date >= date_trunc('month', now() AT TIME ZONE 'America/Lima')::date
WHERE cu.active
GROUP BY cu.full_name, r.label, cu.shift_hours
ORDER BY horas_extra DESC, trabajador;
COMMENT ON VIEW "AHOMv_horas_extra_mes" IS 'Igual al reporte Horas extra de la web (mes actual)';

-- 11. Personal (sin contraseñas) ----------------------------------------------
CREATE VIEW "AHOMv_personal" AS
SELECT cu.id, cu.username AS usuario, cu.full_name AS nombre, cu.email AS correo, r.label AS rol, r.level AS nivel,
       CASE WHEN NOT cu.active THEN 'Inactivo'
            WHEN cu.locked_at IS NOT NULL THEN 'Bloqueado'
            WHEN cu.must_change_password THEN 'Clave temporal'
            ELSE 'Activo' END AS estado,
       cu.last_login_at AT TIME ZONE 'America/Lima' AS ultimo_acceso
FROM "AHOMcuenta" cu JOIN "AHOMrol" r ON r.id = cu.role_id
ORDER BY r.level DESC, cu.full_name;
COMMENT ON VIEW "AHOMv_personal" IS 'Cuentas del personal con rol y estado (nunca muestra password_hash)';

-- 12. Eventos de seguridad de los últimos 7 días ------------------------------
CREATE VIEW "AHOMv_auditoria_seguridad" AS
SELECT au.created_at AT TIME ZONE 'America/Lima' AS fecha, cu.full_name AS usuario, au.action AS evento, au.ip
FROM "AHOMauditoria" au LEFT JOIN "AHOMcuenta" cu ON cu.id = au.user_id
WHERE au.action IN ('auth.failed', 'auth.locked', 'recovery.requested', 'recovery.approved',
                    'recovery.reset_done', 'user.deactivated', 'auth.password_changed')
  AND au.created_at >= now() - INTERVAL '7 days'
ORDER BY au.created_at DESC;
COMMENT ON VIEW "AHOMv_auditoria_seguridad" IS 'Intentos fallidos, bloqueos y recuperaciones recientes';
