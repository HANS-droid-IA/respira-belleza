/**
 * @file views/audit.js
 * @description Bitácora de seguridad: inicios de sesión, bloqueos, cambios de
 * usuarios, accesos a historiales, movimientos de inventario, etc.
 */
import { api } from '../api.js';
import { esc, table, fmtDateTime } from '../ui.js';

/** Traducción legible de los eventos de dominio. */
const LABELS = {
  'auth.login': 'Inicio de sesión', 'auth.failed': 'Intento fallido', 'auth.locked': 'Cuenta bloqueada',
  'auth.password_changed': 'Cambio de contraseña', 'recovery.email_sent': 'Recuperación por correo',
  'recovery.requested': 'Solicitud al gerente', 'recovery.approved': 'Recuperación aprobada',
  'recovery.rejected': 'Recuperación rechazada', 'recovery.reset_done': 'Contraseña restablecida',
  'user.created': 'Usuario creado', 'user.updated': 'Usuario editado', 'user.deactivated': 'Usuario quitado',
  'attendance.check_in': 'Marcó ingreso', 'attendance.check_out': 'Marcó salida', 'attendance.corrected': 'Marcación corregida',
  'patient.created': 'Paciente creado', 'patient.updated': 'Paciente editado', 'records.viewed': 'Vio historiales',
  'record.created': 'Historial subido', 'record.file_downloaded': 'Descargó adjunto',
  'appointment.created': 'Cita creada', 'appointment.rescheduled': 'Cita reprogramada',
  'appointment.status': 'Estado de cita', 'appointment.deleted': 'Cita eliminada',
  'product.created': 'Producto creado', 'product.updated': 'Producto editado',
  'inventory.movement': 'Movimiento de inventario', 'inventory.low_stock': 'Alerta stock bajo',
};
const DANGER = new Set(['auth.failed', 'auth.locked', 'user.deactivated', 'appointment.deleted', 'inventory.low_stock']);

export async function render(el) {
  const rows = await api.get('/audit');
  el.innerHTML = `<div class="card">
    <div class="card__head"><h3>Últimos 300 eventos</h3></div>
    ${table(rows, [
      { label: 'Fecha', render: (r) => fmtDateTime(r.created_at) },
      { label: 'Usuario', render: (r) => esc(r.user_name || 'Sistema') },
      { label: 'Evento', render: (r) => `<span class="badge ${DANGER.has(r.action) ? 'badge--bad' : 'badge--muted'}">${esc(LABELS[r.action] || r.action)}</span>` },
      { label: 'Entidad', render: (r) => r.entity ? `${esc(r.entity)} #${r.entity_id}` : '—' },
      { label: 'Detalle', render: (r) => `<span class="small muted">${esc(r.details || '')}</span>` },
      { label: 'IP', render: (r) => `<span class="small">${esc(r.ip || '')}</span>` },
    ])}
  </div>`;
}
