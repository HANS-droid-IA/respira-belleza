/**
 * @file views/recovery.js
 * @description Solicitudes de recuperación de contraseña que requieren el
 * permiso del Gerente. Al aprobar se genera una contraseña temporal que el
 * gerente entrega en persona al trabajador.
 */
import { api } from '../api.js';
import { esc, table, modal, toast, confirmDialog, fmtDateTime } from '../ui.js';

const BADGE = { pendiente: 'badge--warn', aprobada: 'badge--ok', rechazada: 'badge--bad' };

export async function render(el, session, status = 'pendiente') {
  const rows = await api.get('/recovery-requests', { status });
  el.innerHTML = `
    <div class="card">
      <div class="toolbar">
        <label>Estado <select id="r-status">
          ${['pendiente', 'aprobada', 'rechazada', ''].map((s) => `<option value="${s}" ${s === status ? 'selected' : ''}>${s || 'Todas'}</option>`).join('')}
        </select></label>
      </div>
    </div>
    <div class="card">
      ${table(rows, [
        { label: 'Fecha', render: (r) => fmtDateTime(r.created_at) },
        { label: 'Trabajador', render: (r) => `<b>${esc(r.full_name)}</b><div class="small muted">@${esc(r.username)} · ${esc(r.role_label)}</div>` },
        { label: 'Motivo', render: (r) => esc(r.reason || '—') },
        { label: 'Estado', render: (r) => `<span class="badge ${BADGE[r.status]}">${r.status}</span>${r.reviewer_name ? `<div class="small muted">por ${esc(r.reviewer_name)}</div>` : ''}` },
        { label: '', cls: 'actions', render: (r) => r.status === 'pendiente' && r.user_id !== session.user.id ? `
          <button class="btn btn--primary btn--sm" data-ok="${r.id}">Aprobar</button>
          <button class="btn btn--danger btn--sm" data-no="${r.id}">Rechazar</button>` : '' },
      ], 'No hay solicitudes')}
    </div>`;

  const refresh = () => render(el, session, status);
  el.querySelector('#r-status').addEventListener('change', (e) => render(el, session, e.target.value));

  el.querySelectorAll('[data-ok]').forEach((b) => b.addEventListener('click', async () => {
    const r = rows.find((x) => x.id === Number(b.dataset.ok));
    if (!(await confirmDialog(`¿Verificaste la identidad de ${r.full_name}? Se generará una contraseña temporal.`, 'Aprobar'))) return;
    try {
      const { tempPassword } = await api.post(`/recovery-requests/${r.id}/approve`);
      modal({
        title: 'Contraseña temporal generada',
        body: `<p>Entrégala <b>en persona</b> a ${esc(r.full_name)}. Deberá cambiarla al iniciar sesión.</p>
          <div class="secret">${esc(tempPassword)}</div>
          <p class="small muted">Por seguridad no se volverá a mostrar.</p>
          <div class="modal__foot"><button class="btn btn--primary" data-close>Listo</button></div>`,
      });
      refresh();
    } catch (e) { toast(e.message, 'bad'); }
  }));

  el.querySelectorAll('[data-no]').forEach((b) => b.addEventListener('click', async () => {
    if (!(await confirmDialog('¿Rechazar esta solicitud?', 'Rechazar'))) return;
    try { await api.post(`/recovery-requests/${b.dataset.no}/reject`); toast('Solicitud rechazada'); refresh(); }
    catch (e) { toast(e.message, 'bad'); }
  }));
}
