/**
 * @file views/overtime.js
 * @description Reporte de horas trabajadas y horas extra del personal
 * (Gerente / Administrador), con detalle, corrección y exportación CSV.
 */
import { api } from '../api.js';
import { esc, table, modal, bindForm, toast, fmtTime, fmtDate } from '../ui.js';

/** Convierte ISO UTC a valor para <input type="datetime-local"> en hora de Lima. */
const toLocalInput = (iso) => {
  if (!iso) return '';
  const d = new Date(new Date(iso).toLocaleString('en-US', { timeZone: 'America/Lima' }));
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
};
/** Valor local de Lima → ISO (Lima es UTC-5 todo el año, sin horario de verano). */
const fromLocalInput = (v) => (v ? new Date(`${v}:00-05:00`).toISOString() : undefined);

export async function render(el, session, params = {}) {
  const rep = await api.get('/attendance/overtime', params);
  const max = Math.max(1, ...rep.rows.map((r) => r.overtime_hours));
  const total = rep.rows.reduce((s, r) => s + r.overtime_hours, 0);

  el.innerHTML = `
    <div class="card">
      <form class="toolbar" id="ot-filter">
        <label>Desde <input type="date" name="from" value="${rep.from}" /></label>
        <label>Hasta <input type="date" name="to" value="${rep.to}" /></label>
        <button class="btn btn--primary">Consultar</button>
        <div class="spacer"></div>
        <button type="button" class="btn btn--ghost" id="csv">⬇ Exportar CSV</button>
      </form>
    </div>
    <div class="card">
      <div class="card__head"><h3>Horas extra por trabajador</h3><span class="badge badge--blush">Total: ${total.toFixed(2)} h</span></div>
      ${table(rep.rows, [
        { label: 'Trabajador', render: (r) => `<b>${esc(r.full_name)}</b><div class="small muted">${esc(r.role_label)}</div>` },
        { label: 'Jornada', cls: 'num', render: (r) => `${r.shift_hours} h` },
        { label: 'Días', cls: 'num', render: (r) => r.days },
        { label: 'Horas trabajadas', cls: 'num', render: (r) => r.worked_hours.toFixed(2) },
        { label: 'Horas extra', cls: 'num', render: (r) => `<b>${r.overtime_hours.toFixed(2)}</b>` },
        { label: '', render: (r) => `<meter min="0" max="${max}" value="${r.overtime_hours}"></meter>` },
        { label: '', cls: 'actions', render: (r) => `<button class="btn btn--ghost btn--sm" data-detail="${r.user_id}" data-name="${esc(r.full_name)}">Detalle</button>` },
      ])}
    </div>`;

  el.querySelector('#ot-filter').addEventListener('submit', (e) => {
    e.preventDefault();
    render(el, session, Object.fromEntries(new FormData(e.target)));
  });

  el.querySelector('#csv').addEventListener('click', () => {
    const lines = [['Trabajador', 'Rol', 'Jornada', 'Dias', 'Horas trabajadas', 'Horas extra']]
      .concat(rep.rows.map((r) => [r.full_name, r.role_label, r.shift_hours, r.days, r.worked_hours, r.overtime_hours]));
    const csv = lines.map((l) => l.map((v) => `"${String(v).replace(/"/g, '""')}"`).join(',')).join('\n');
    const a = Object.assign(document.createElement('a'), {
      href: URL.createObjectURL(new Blob(['﻿' + csv], { type: 'text/csv' })),
      download: `horas-extra_${rep.from}_${rep.to}.csv`,
    });
    a.click();
  });

  el.querySelectorAll('[data-detail]').forEach((b) => b.addEventListener('click', () =>
    openDetail(Number(b.dataset.detail), b.dataset.name, rep, session, () => render(el, session, params))));
}

/** Detalle de marcaciones de un trabajador, con corrección administrativa. */
async function openDetail(userId, name, rep, session, refresh) {
  const rows = await api.get('/attendance', { userId, from: rep.from, to: rep.to });
  const canEdit = session.can('attendance:edit');
  const close = modal({
    title: `Marcaciones · ${name}`, wide: true,
    body: table(rows, [
      { label: 'Fecha', render: (r) => fmtDate(r.work_date) },
      { label: 'Ingreso', render: (r) => fmtTime(r.check_in) },
      { label: 'Salida', render: (r) => fmtTime(r.check_out) },
      { label: 'Horas', cls: 'num', render: (r) => r.worked_hours.toFixed(2) },
      { label: 'Extra', cls: 'num', render: (r) => r.overtime_hours.toFixed(2) },
      { label: '', cls: 'actions', render: (r) => canEdit ? `<button class="btn btn--ghost btn--sm" data-edit="${r.id}">Corregir</button>` : '' },
    ], 'Sin marcaciones en el periodo'),
    onMount(root) {
      root.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () => {
        const r = rows.find((x) => x.id === Number(b.dataset.edit));
        close();
        modal({
          title: 'Corregir marcación',
          body: `<form class="grid" novalidate>
            <label>Ingreso <input type="datetime-local" name="check_in" value="${toLocalInput(r.check_in)}" required /></label>
            <label>Salida <input type="datetime-local" name="check_out" value="${toLocalInput(r.check_out)}" /></label>
            <label>Motivo de la corrección <input name="notes" value="${esc(r.notes || '')}" required /></label>
            <div class="form-msg"></div>
            <div class="modal__foot"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
            <button class="btn btn--primary" type="submit">Guardar</button></div></form>`,
          onMount(r2, close2) {
            bindForm(r2.querySelector('form'), async (d) => {
              await api.patch(`/attendance/${r.id}`, {
                check_in: fromLocalInput(d.check_in), check_out: fromLocalInput(d.check_out), notes: d.notes,
              });
              close2(); toast('Marcación corregida', 'ok'); refresh();
            });
          },
        });
      }));
    },
  });
}
