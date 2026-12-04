/**
 * @file views/dashboard.js
 * @description Panel de inicio: indicadores según el rol + citas del día.
 */
import { api } from '../api.js';
import { esc, money, table, fmtLocal, fmtTime, todayLocal, STATUS_BADGE, STATUS_LABEL } from '../ui.js';

const stat = (label, value, mod = '') =>
  `<div class="card stat ${mod}"><div class="stat__label">${esc(label)}</div><div class="stat__value ${String(value).length > 11 ? 'stat__value--sm' : ''}">${esc(value)}</div></div>`;

export async function render(el, session) {
  const d = await api.get('/dashboard');
  const u = session.user;
  const hour = Number(new Date().toLocaleString('en-US', { timeZone: 'America/Lima', hour: 'numeric', hour12: false }));
  const greet = hour < 12 ? 'Buenos días' : hour < 19 ? 'Buenas tardes' : 'Buenas noches';

  const stats = [];
  if (d.appointmentsToday !== undefined) stats.push(stat(u.role === 'medico' ? 'Mis citas hoy' : 'Citas hoy', d.appointmentsToday));
  if (d.patients !== undefined) stats.push(stat('Pacientes', d.patients));
  if (d.inventory) {
    stats.push(stat('Productos con stock bajo', d.inventory.low_stock || 0, d.inventory.low_stock ? 'stat--warn' : ''));
  }
  if (d.staffActive !== undefined) {
    stats.push(stat('Personal trabajando ahora', `${d.staffWorkingNow}/${d.staffActive}`));
    stats.push(stat('Horas extra del mes', d.overtimeMonth));
    stats.push(stat('Cuentas bloqueadas', d.lockedAccounts, d.lockedAccounts ? 'stat--bad' : ''));
    stats.push(stat('Valor del inventario', money(d.inventory?.total_value)));
  }
  if (d.sales) {   // módulo comercial
    const mine = !session.can('sales:manage');
    stats.push(stat(`${mine ? 'Mis ventas de hoy' : 'Ventas de hoy'} (${d.sales.today_count})`, money(d.sales.today_total)));
    stats.push(stat(mine ? 'Mis ventas del mes' : 'Ventas del mes', money(d.sales.month_total)));
    if (!mine) stats.push(stat('Ventas por verificar', d.sales.pending, d.sales.pending ? 'stat--warn' : ''));
  }
  if (d.pendingRecoveries !== undefined) {
    stats.push(stat('Recuperaciones pendientes', d.pendingRecoveries, d.pendingRecoveries ? 'stat--warn' : ''));
  }

  const open = d.attendance.open;
  let appts = '';
  if (session.can('appointments:view')) {
    const today = todayLocal();
    const list = await api.get('/appointments', { from: today, to: today });
    appts = `<div class="card"><div class="card__head"><h3>Agenda de hoy</h3><a href="#/citas">Ver agenda completa →</a></div>
      ${table(list, [
        { label: 'Hora', render: (r) => `${fmtLocal(r.start_at).slice(6)}` },
        { label: 'Paciente', render: (r) => esc(r.patient_name) },
        { label: 'Servicio', render: (r) => esc(r.service) },
        { label: 'Médico', render: (r) => esc(r.doctor_name) },
        { label: 'Estado', render: (r) => `<span class="${STATUS_BADGE[r.status]}">${STATUS_LABEL[r.status]}</span>` },
      ], 'No hay citas para hoy')}</div>`;
  }

  el.innerHTML = `
    <div class="card welcome">
      <img src="/img/bienvenida.svg" alt="" class="welcome__art" />
      <div class="welcome__text">
        <div class="welcome__script">Respira Belleza · ${esc(u.role_label)}</div>
        <h2>${greet}, ${esc(u.full_name.split(' ')[0])}</h2>
        <div class="muted">${esc(new Date().toLocaleDateString('es-PE', { timeZone: 'America/Lima', dateStyle: 'full' }))}</div>
      </div>
      ${session.can('sales:create') ? '<a class="btn btn--ghost" href="#/punto-venta">🛒 Nueva venta</a>' : ''}
      ${session.can('attendance:self') ? `<a class="btn ${open ? 'btn--blush' : 'btn--primary'}" href="#/asistencia">
        ${open ? `En turno desde ${fmtTime(open.check_in)} · Marcar salida` : 'Marcar ingreso'}</a>` : ''}
    </div>
    ${stats.length ? `<div class="grid grid--stats">${stats.join('')}</div>` : ''}
    ${appts}`;
}
