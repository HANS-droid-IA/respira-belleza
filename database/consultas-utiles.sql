-- =============================================================================
--  RESPIRA BELLEZA · Consultas útiles para pgAdmin (base "AHOMcuenta")
--  Abre: pgAdmin → AHOMcuenta → clic derecho → Query Tool, pega y ejecuta (F5).
--  Los nombres AHOM van entre comillas dobles porque tienen mayúsculas.
-- =============================================================================

-- ---------- Vistas listas (V2__consultas_vistas.sql) -------------------------
SELECT * FROM "AHOMv_citas_hoy";               -- agenda de hoy
SELECT * FROM "AHOMv_agenda_semana";           -- carga de la próxima semana
SELECT * FROM "AHOMv_productividad_medico";    -- atendidas / inasistencias por médico
SELECT * FROM "AHOMv_servicios_ranking";       -- servicios más pedidos
SELECT * FROM "AHOMv_pacientes_resumen";       -- consultas, última visita, próxima cita
SELECT * FROM "AHOMv_stock_bajo";              -- alerta de stock
SELECT * FROM "AHOMv_productos_por_vencer";    -- vencen en 60 días
SELECT * FROM "AHOMv_inventario_por_categoria";-- valor del almacén
SELECT * FROM "AHOMv_kardex" LIMIT 100;        -- últimos movimientos
SELECT * FROM "AHOMv_horas_extra_mes";         -- horas extra del mes
SELECT * FROM "AHOMv_personal";                -- personal y estado de cuentas
SELECT * FROM "AHOMv_auditoria_seguridad";     -- eventos de seguridad (7 días)

-- ---------- Conteo general (debe coincidir con la web) ------------------------
SELECT 'Cuentas' AS tabla, count(*) FROM "AHOMcuenta"
UNION ALL SELECT 'Pacientes', count(*) FROM "AHOMpaciente"
UNION ALL SELECT 'Productos', count(*) FROM "AHOMproducto"
UNION ALL SELECT 'Movimientos', count(*) FROM "AHOMmovimiento"
UNION ALL SELECT 'Citas', count(*) FROM "AHOMcita"
UNION ALL SELECT 'Consultas médicas', count(*) FROM "AHOMconsulta"
UNION ALL SELECT 'Marcaciones', count(*) FROM "AHOMasistencia";

-- ---------- Historial médico de un paciente por DNI ---------------------------
SELECT h.created_at AT TIME ZONE 'America/Lima' AS fecha, h.title, h.diagnosis, h.treatment, cu.full_name AS medico
FROM "AHOMconsulta" h
JOIN "AHOMpaciente" p ON p.id = h.patient_id
JOIN "AHOMcuenta" cu ON cu.id = h.author_id
WHERE p.dni = '45871236'          -- ← cambia el DNI
ORDER BY h.created_at DESC;

-- ---------- Productos de una categoría ordenados por valor --------------------
SELECT sku, name, stock, unit_cost, round(stock * unit_cost, 2) AS valor
FROM "AHOMproducto" WHERE category = 'Inyectables estéticos'
ORDER BY valor DESC;

-- =============================================================================
--  MÓDULO COMERCIAL (fusión EstéticaPlus · migración V3)
-- =============================================================================
SELECT * FROM "AHOMv_ventas_dia";               -- ventas y ticket promedio por día
SELECT * FROM "AHOMv_ventas_vendedor";          -- ranking de vendedores
SELECT * FROM "AHOMv_productos_mas_vendidos";   -- unidades e ingresos por producto
SELECT * FROM "AHOMv_ventas_pendientes";        -- ventas por verificar (caja)
SELECT * FROM "AHOMv_catalogo";                 -- árbol familia › categoría con totales
SELECT * FROM "AHOMv_tratamientos";             -- tratamientos con citas atendidas y próximas

-- Detalle completo de una venta por su código
SELECT v.code, v.sold_at AT TIME ZONE 'America/Lima' AS fecha, v.status, c.full_name AS vendedor,
       p.full_name AS cliente, pr.name AS producto, d.quantity, d.unit_price, d.subtotal, v.total
FROM "AHOMventa" v
JOIN "AHOMcuenta" c ON c.id = v.seller_id
LEFT JOIN "AHOMpaciente" p ON p.id = v.patient_id
JOIN "AHOMdetalle" d ON d.sale_id = v.id
JOIN "AHOMproducto" pr ON pr.id = d.product_id
WHERE v.code = 'V261120-XXXXXX';   -- ← cambie el código

-- Kardex generado por las ventas (salidas) y anulaciones (reingresos)
SELECT m.created_at AT TIME ZONE 'America/Lima' AS fecha, p.name, m.type, m.quantity, m.stock_after, m.reason
FROM "AHOMmovimiento" m JOIN "AHOMproducto" p ON p.id = m.product_id
WHERE m.sale_id IS NOT NULL ORDER BY m.created_at DESC LIMIT 50;

-- =============================================================================
--  PÁGINA WEB PÚBLICA (migración V4)
-- =============================================================================
SELECT * FROM "AHOMv_reservas_web";        -- citas reservadas por pacientes desde la web
SELECT * FROM "AHOMv_portal_pacientes";    -- cuentas web de pacientes (registro, último ingreso, bloqueo)

-- Desbloquear la cuenta web de un paciente (bloqueada 15 min tras 5 intentos)
-- UPDATE "AHOMportal" SET failed_attempts = 0, locked_until = NULL WHERE lower(email) = lower('correo@ejemplo.com');

-- =============================================================================
--  V5 · DNI, notificaciones y presentaciones
-- =============================================================================
SELECT * FROM "AHOMv_notificaciones";      -- avisos de bienvenida / confirmación / cancelación (correo)
SELECT * FROM "AHOMv_documentos";          -- biblioteca de presentaciones y documentos
SELECT estado, canal, count(*) FROM "AHOMv_notificaciones" GROUP BY 1, 2 ORDER BY 1, 2;
SELECT username, full_name, dni FROM "AHOMcuenta" WHERE dni IS NOT NULL;   -- personal con DNI

-- V6 · Evaluaciones para rinoplastia
SELECT * FROM "AHOMv_evaluaciones_rino" ORDER BY fecha DESC;
SELECT e.data ->> 'giba' AS giba, count(*) FROM "AHOMevaluacion_rino" e GROUP BY 1;   -- ejemplo de consulta al JSON
