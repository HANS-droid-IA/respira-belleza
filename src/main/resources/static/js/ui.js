/**
 * @file js/ui.js
 * @description Utilidades de interfaz: escape de HTML, modales, toasts,
 * formateo de fechas y lectura de formularios.
 *
 * SEGURIDAD: todo dato que venga del servidor se inserta pasando por `esc()`
 * para evitar XSS (además de la CSP estricta del servidor).
 */

/** Escapa texto para insertarlo en HTML. */
export const esc = (v) => String(v ?? '').replace(/[&<>"']/g,
  (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

export const $ = (sel, root = document) => root.querySelector(sel);

/* ─────────────── Formatos (zona horaria de Lima) ─────────────── */
const TZ = 'America/Lima';
export const fmtDateTime = (iso) => iso ? new Date(iso.includes('T') || iso.endsWith('Z') ? iso : iso.replace(' ', 'T') + 'Z')
  .toLocaleString('es-PE', { timeZone: TZ, dateStyle: 'medium', timeStyle: 'short' }) : '—';
export const fmtTime = (iso) => iso ? new Date(iso).toLocaleTimeString('es-PE', { timeZone: TZ, hour: '2-digit', minute: '2-digit' }) : '—';
/** Para 'YYYY-MM-DDTHH:MM' locales (citas): se muestran tal cual, sin conversión. */
export const fmtLocal = (s) => s ? `${s.slice(8, 10)}/${s.slice(5, 7)} ${s.slice(11, 16)}` : '—';
export const fmtDate = (d) => d ? `${d.slice(8, 10)}/${d.slice(5, 7)}/${d.slice(0, 4)}` : '—';
export const money = (n) => `S/ ${Number(n || 0).toLocaleString('es-PE', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
export const todayLocal = () => new Date().toLocaleDateString('en-CA', { timeZone: TZ });

/** Lee un formulario como objeto plano. */
export const formData = (form) => Object.fromEntries(new FormData(form).entries());

/* ─────────────── Toasts ─────────────── */
export function toast(msg, type = '') {
  const el = document.createElement('div');
  el.className = `toast ${type ? 'toast--' + type : ''}`;
  el.textContent = msg;
  $('#toasts').append(el);
  setTimeout(() => el.remove(), 4200);
}

/* ─────────────── Modal ─────────────── */
/**
 * Abre un modal.
 * @param {{title:string, body:string, wide?:boolean, closable?:boolean, onMount?:(root:HTMLElement, close:Function)=>void}} opts
 * @returns {() => void} función para cerrarlo
 */
export function modal({ title, body, wide = false, closable = true, sticky = false, onMount }) {
  const root = $('#modal-root');
  const wrap = document.createElement('div');
  wrap.className = 'modal-backdrop';
  wrap.innerHTML = `
    <div class="modal ${wide ? 'modal--wide' : ''} ${sticky ? 'modal--xl' : ''}" role="dialog" aria-modal="true" aria-label="${esc(title)}">
      <div class="modal__head"><h2>${esc(title)}</h2>
        ${closable ? '<button class="icon-btn" data-close aria-label="Cerrar">✕</button>' : ''}</div>
      <div class="modal__body">${body}</div>
    </div>`;
  const close = () => wrap.remove();
  if (closable) {
    wrap.addEventListener('click', (e) => { if ((!sticky && e.target === wrap) || e.target.closest('[data-close]')) close(); });
  }
  root.append(wrap);
  wrap.querySelector('input,select,textarea,button:not([data-close])')?.focus();
  onMount?.(wrap, close);
  return close;
}

/** Confirmación (promesa). */
export const confirmDialog = (message, okText = 'Confirmar') => new Promise((resolve) => {
  modal({
    title: 'Confirmar acción',
    body: `<p>${esc(message)}</p><div class="modal__foot">
      <button class="btn btn--ghost" data-close>Cancelar</button>
      <button class="btn btn--primary" data-ok>${esc(okText)}</button></div>`,
    onMount: (root, close) => {
      root.querySelector('[data-ok]').addEventListener('click', () => { close(); resolve(true); });
      root.querySelectorAll('[data-close]').forEach((b) => b.addEventListener('click', () => resolve(false)));
    },
  });
});

/**
 * Conecta un formulario dentro de un modal con su acción async.
 * Muestra errores del servidor en `.form-msg` sin cerrar el modal.
 */
export function bindForm(form, action) {
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const msg = form.querySelector('.form-msg');
    const btn = form.querySelector('[type=submit]');
    if (msg) { msg.textContent = ''; msg.className = 'form-msg'; }
    form.querySelectorAll('.is-invalid').forEach((i) => i.classList.remove('is-invalid'));
    btn && (btn.disabled = true);
    try { await action(formData(form), form); } catch (err) {
      if (msg) msg.textContent = err.message; else toast(err.message, 'bad');
      // Perfil duplicado u otro error de un campo: se resalta el campo culpable
      const field = err.data?.field && form.querySelector(`[name="${CSS.escape(err.data.field)}"]`);
      if (field) {
        field.classList.add('is-invalid');
        field.focus();
        field.addEventListener('input', () => field.classList.remove('is-invalid'), { once: true });
      }
    } finally { btn && (btn.disabled = false); }
  });
}

/** Tabla simple: columnas [{ label, render(row), cls }]. */
export function table(rows, columns, emptyText = 'Sin registros') {
  if (!rows.length) return `<div class="empty">${esc(emptyText)}</div>`;
  return `<div class="table-wrap"><table>
    <thead><tr>${columns.map((c) => `<th class="${c.cls || ''}">${esc(c.label)}</th>`).join('')}</tr></thead>
    <tbody>${rows.map((r) => `<tr>${columns.map((c) => `<td class="${c.cls || ''}">${c.render(r)}</td>`).join('')}</tr>`).join('')}</tbody>
  </table></div>`;
}

/** Etiquetas de estado de citas. */
export const STATUS_BADGE = {
  programada: 'badge', confirmada: 'badge badge--ok', atendida: 'badge badge--muted',
  cancelada: 'badge badge--bad', no_asistio: 'badge badge--warn',
};
export const STATUS_LABEL = {
  programada: 'Programada', confirmada: 'Confirmada', atendida: 'Atendida', cancelada: 'Cancelada', no_asistio: 'No asistió',
};
