/**
 * @file views/notifications.js
 * @description Bandeja de avisos automáticos por correo (bienvenida, confirmación y cancelación de
 * citas). Muestra si el correo está activo o en modo demostración, verifica la conexión con el
 * servidor SMTP (Brevo), envía un correo de prueba, muestra el mensaje exacto y reintenta los que fallaron.
 */
import { api } from '../api.js';
import { esc, table, toast, fmtDateTime, modal } from '../ui.js';

const KINDS = { bienvenida: '👋 Bienvenida', cita_confirmada: '✅ Cita confirmada', cita_cancelada: '❌ Cita cancelada' };
const CHANNELS = { email: '✉️ Correo', interno: '🗂 Interno (sin correo)' };
const STATUS = {
  enviado: ['Enviado', 'badge badge--ok'], simulado: ['Modo demostración', 'badge badge--muted'],
  pendiente: ['Enviando…', 'badge badge--warn'], error: ['Error', 'badge badge--bad'],
};

export async function render(el, session, f = { status: '', channel: '', kind: '' }) {
  const [st, rows] = await Promise.all([api.get('/notifications/status'), api.get('/notifications', f)]);
  const chan = (name, mode, how) => `<div class="card channel ${mode === 'real' ? 'channel--on' : ''}">
      <div class="channel__head"><b>${name}</b><span class="${mode === 'real' ? 'badge badge--ok' : 'badge badge--muted'}">${mode === 'real' ? 'Activo' : 'Modo demostración'}</span></div>
      <p class="small muted">${mode === 'real' ? 'Los avisos se están entregando.' : how}</p></div>`;

  el.innerHTML = `
    <div class="grid grid--stats">
      ${chan('✉️ Correo', st.email, 'Los avisos se guardan y se ven aquí, pero no salen. Configura el SMTP (Brevo o Gmail) en <code>config/application.properties</code> (ver README).')}
      <div class="card stat"><div class="stat__label">Últimos 30 días</div><div class="stat__value">${st.stats.total}</div>
        <div class="small muted">${st.stats.enviados} enviados · ${st.stats.simulados} demostración · ${st.stats.errores} con error</div></div>
    </div>
    <details class="card chk-setup" id="mail-setup">
      <summary><b>✉️ Verificar correo</b> <span class="small muted">conexión con el servidor (Brevo), remitente y correo de prueba</span></summary>
      <div id="mail-check" class="mt"><div class="empty">Abre esta sección para verificar…</div></div>
    </details>
    <div class="card">
      <form class="toolbar" id="n-filter">
        <label>Tipo <select name="kind"><option value="">Todos</option>${Object.entries(KINDS).map(([k, v]) => `<option value="${k}" ${f.kind === k ? 'selected' : ''}>${v}</option>`).join('')}</select></label>
        <label>Canal <select name="channel"><option value="">Todos</option>${Object.entries(CHANNELS).map(([k, v]) => `<option value="${k}" ${f.channel === k ? 'selected' : ''}>${v}</option>`).join('')}</select></label>
        <label>Estado <select name="status"><option value="">Todos</option>${Object.entries(STATUS).map(([k, [v]]) => `<option value="${k}" ${f.status === k ? 'selected' : ''}>${v}</option>`).join('')}</select></label>
        <button class="btn btn--ghost">Filtrar</button>
      </form>
    </div>
    <div class="card">
      ${table(rows, [
        { label: 'Fecha', render: (r) => fmtDateTime(r.created_at) },
        { label: 'Aviso', render: (r) => `${KINDS[r.kind] || esc(r.kind)}${r.appointment_id ? ` <span class="small muted">cita #${r.appointment_id}</span>` : ''}` },
        { label: 'Para', render: (r) => `<b>${esc(r.recipient || '—')}</b><div class="small muted">${CHANNELS[r.channel]} · ${esc(r.destination || 'sin dato de contacto')}</div>` },
        { label: 'Estado', render: (r) => `<span class="${STATUS[r.status][1]}">${STATUS[r.status][0]}</span>
          ${r.error ? `<div class="small text-bad">${esc(r.error)}</div>` : ''}` },
        { label: '', cls: 'actions', render: (r) => `<button class="btn btn--ghost btn--sm" data-see="${r.id}">Ver mensaje</button>
          ${r.status === 'error' ? `<button class="btn btn--ghost btn--sm" data-retry="${r.id}">Reintentar</button>` : ''}` },
      ], 'Aún no hay avisos')}
    </div>`;

  el.querySelector('#n-filter').addEventListener('submit', (e) => {
    e.preventDefault();
    render(el, session, Object.fromEntries(new FormData(e.target).entries()));
  });
  el.querySelectorAll('[data-see]').forEach((b) => b.addEventListener('click', () => {
    const n = rows.find((r) => r.id === Number(b.dataset.see));
    modal({ title: n.subject, body: `<p class="small muted">${CHANNELS[n.channel]} → ${esc(n.destination || '—')}</p><pre class="message">${esc(n.body)}</pre>` });
  }));
  const setup = el.querySelector('#mail-setup');
  setup.addEventListener('toggle', () => { if (setup.open && !setup.dataset.loaded) { setup.dataset.loaded = '1'; mailCheck(el.querySelector('#mail-check'), session); } });
  el.querySelectorAll('[data-retry]').forEach((b) => b.addEventListener('click', async () => {
    try { await api.post(`/notifications/${b.dataset.retry}/retry`); toast('Reintento en curso', 'ok'); setTimeout(() => render(el, session, f), 1500); } catch (e) { toast(e.message, 'bad'); }
  }));
}

/* ─────────── Verificación del correo ─────────── */

async function mailCheck(box, session) {
  box.innerHTML = '<div class="empty">Conectando con el servidor de correo…</div>';
  let c;
  try { c = await api.get('/notifications/email/check'); } catch (e) { box.innerHTML = `<div class="alert alert--bad">${esc(e.message)}</div>`; return; }
  const item = (label, value, ok) => `<div><span class="small muted">${label}</span>${ok
    ? `<b>${esc(value)}</b>` : `<span class="badge badge--bad">${esc(value || 'Falta')}</span>`}</div>`;
  box.innerHTML = `
    <div class="chk-grid">
      ${item('Servidor SMTP', c.servidor, !!c.servidor)}
      ${item('Usuario SMTP', c.usuario, !!c.usuario)}
      ${item('Clave SMTP', c.clave ? 'Configurada' : 'Falta', c.clave)}
      ${item('Remitente (app.mail-from)', c.remitente, c.remitente_configurado)}
    </div>
    ${c.conexion.ok ? `<div class="alert alert--ok mt">✅ ${esc(c.conexion.detalle)}</div>` : `<div class="alert alert--bad mt">${esc(c.conexion.error)}</div>`}
    ${c.remitente_aviso ? `<div class="alert mt">⚠️ ${esc(c.remitente_aviso)}</div>` : ''}
    <form class="row mt chk-test" novalidate>
      <input name="to" type="email" placeholder="Correo de prueba (ej.: tucorreo@gmail.com)" value="${esc(session?.user?.email || '')}" />
      <button class="btn btn--primary btn--sm" ${c.conexion.ok ? '' : 'disabled'}>Enviar correo de prueba</button>
      <button type="button" class="btn btn--ghost btn--sm" data-recheck>↻ Verificar de nuevo</button>
    </form>
    <div class="form-msg"></div>`;
  box.querySelector('[data-recheck]').addEventListener('click', () => mailCheck(box, session));
  const form = box.querySelector('.chk-test');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const msg = box.querySelector('.form-msg');
    msg.className = 'form-msg'; msg.textContent = 'Enviando…';
    try {
      const r = await api.post('/notifications/email/test', { to: form.to.value });
      msg.className = 'form-msg ok';
      msg.textContent = `✅ El servidor aceptó el correo para ${r.to}. Revisa la bandeja de entrada (y spam). Si no llega en unos minutos, el remitente ${r.from} no está verificado en Brevo.`;
    } catch (err) { msg.textContent = err.message; }
  });
}
