/**
 * @file views/attendance.js
 * @description Marcación de ingreso / salida del propio usuario y su historial.
 */
import { api } from '../api.js';
import { esc, table, toast, fmtTime, fmtDate } from '../ui.js';

let timer;

export async function render(el) {
  clearInterval(timer);
  const [{ open }, rows] = await Promise.all([api.get('/attendance/status'), api.get('/attendance')]);
  const totalOt = rows.reduce((s, r) => s + r.overtime_hours, 0);

  el.innerHTML = `
    <div class="grid grid--2">
      <div class="card clock">
        <div class="muted">Hora actual (Lima)</div>
        <div class="clock__time" id="clock">--:--:--</div>
        <div class="clock__state">${open
          ? `🟢 En turno desde <b>${fmtTime(open.check_in)}</b> · <span id="elapsed"></span>`
          : '⚪ Fuera de turno'}</div>
        <button class="btn btn--xl ${open ? 'btn--blush' : 'btn--primary'}" id="punch">
          ${open ? 'Marcar salida' : 'Marcar ingreso'}</button>
      </div>
      <div class="card">
        <h3>Resumen</h3>
        <div class="grid grid--stats">
          <div class="stat"><div class="stat__label">Registros</div><div class="stat__value">${rows.length}</div></div>
          <div class="stat"><div class="stat__label">Horas extra acumuladas</div><div class="stat__value">${totalOt.toFixed(2)}</div></div>
        </div>
        <p class="small muted">Las horas extra se calculan automáticamente al marcar la salida: todo lo que supere tu jornada diaria pactada.</p>
      </div>
    </div>
    <div class="card"><div class="card__head"><h3>Mis marcaciones</h3></div>
      ${table(rows, [
        { label: 'Fecha', render: (r) => fmtDate(r.work_date) },
        { label: 'Ingreso', render: (r) => fmtTime(r.check_in) },
        { label: 'Salida', render: (r) => r.check_out ? fmtTime(r.check_out) : '<span class="badge badge--ok">En curso</span>' },
        { label: 'Horas', cls: 'num', render: (r) => r.worked_hours.toFixed(2) },
        { label: 'Extra', cls: 'num', render: (r) => r.overtime_hours > 0 ? `<span class="badge badge--blush">+${r.overtime_hours.toFixed(2)}</span>` : '—' },
        { label: 'Nota', render: (r) => esc(r.notes || '') + (r.edited_by ? ' <span class="badge badge--muted">corregido</span>' : '') },
      ], 'Aún no tienes marcaciones')}
    </div>`;

  // Reloj en vivo
  const tick = () => {
    const c = document.getElementById('clock');
    if (!c) return clearInterval(timer);
    c.textContent = new Date().toLocaleTimeString('es-PE', { timeZone: 'America/Lima' });
    const e = document.getElementById('elapsed');
    if (e && open) {
      const m = Math.floor((Date.now() - new Date(open.check_in)) / 60000);
      e.textContent = `${Math.floor(m / 60)} h ${m % 60} min`;
    }
  };
  tick(); timer = setInterval(tick, 1000);

  el.querySelector('#punch').addEventListener('click', async (ev) => {
    ev.target.disabled = true;
    try {
      const r = await api.post(open ? '/attendance/check-out' : '/attendance/check-in', {});
      toast(open ? `Salida registrada · ${r.worked_hours} h (${r.overtime_hours} extra)` : 'Ingreso registrado', 'ok');
      render(el);
    } catch (err) { toast(err.message, 'bad'); ev.target.disabled = false; }
  });
}
