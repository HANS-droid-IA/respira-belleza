/**
 * @file js/sitio/cuenta.js
 * @description "Mi cuenta" del paciente (equivale al panel de CLIENTE de EstéticaPlus):
 *   - Iniciar sesión / crear cuenta (bloqueo de 15 min al 4.º intento fallido).
 *   - Asistente de reserva en 4 pasos: tratamiento → especialista → día → horario.
 *   - Mis citas (próximas e historial) con cancelación hasta 2 horas antes.
 * El token de paciente solo sirve en /api/portal/** (nunca en la intranet).
 */
import { api, esc, money, $, $$, toast, portalToken, initials, AREA, AREA_IMG } from './comun.js';
import { openModal } from './visor.js';

const S = { me: null, treatments: [], doctors: [], pick: {} };
const DAYS = ['dom', 'lun', 'mar', 'mié', 'jue', 'vie', 'sáb'];
const MONTHS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'set', 'oct', 'nov', 'dic'];
const STATUS = {
  programada: ['Programada', 'chip'], confirmada: ['Confirmada', 'chip chip--ok'], atendida: ['Atendida', 'chip chip--muted'],
  cancelada: ['Cancelada', 'chip chip--bad'], no_asistio: ['No asistió', 'chip chip--warn'],
};
const limaToday = () => new Date().toLocaleDateString('en-CA', { timeZone: 'America/Lima' });
const addDays = (ymd, n) => { const d = new Date(`${ymd}T12:00:00Z`); d.setUTCDate(d.getUTCDate() + n); return d.toISOString().slice(0, 10); };
const fmtLong = (ymd) => new Date(`${ymd}T12:00:00Z`).toLocaleDateString('es-PE', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' });

/* ════════════════ Acceso ════════════════ */
function showAuth(tab = 'login') {
  $('#portal').hidden = true;
  $('#auth').hidden = false;
  $('#page-title').textContent = 'Mi cuenta';
  $('#page-lead').textContent = location.hash === '#reservar'
    ? 'Para reservar, inicia sesión o crea tu cuenta (toma menos de un minuto).'
    : 'Reserva tus citas en línea y revisa tus próximas consultas.';
  switchTab(tab);
}

function switchTab(tab) {
  $$('#auth [data-tab]').forEach((b) => b.classList.toggle('is-active', b.dataset.tab === tab));
  $('#login-form').hidden = tab !== 'login';
  $('#register-form').hidden = tab !== 'register';
  $(`#${tab === 'login' ? 'login' : 'register'}-form input`)?.focus();
}

function bind(form, action) {
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const msg = form.querySelector('.form-msg');
    const btn = form.querySelector('[type=submit]');
    msg.textContent = ''; msg.className = msg.className.replace(' ok', '');
    $$('.is-invalid', form).forEach((i) => i.classList.remove('is-invalid'));
    btn.disabled = true;
    try { await action(Object.fromEntries(new FormData(form).entries()), form); } catch (err) {
      msg.textContent = err.message;
      const f = err.field && form.elements[err.field];               // perfil duplicado: se marca el campo
      if (f) { f.classList.add('is-invalid'); f.focus(); f.addEventListener('input', () => f.classList.remove('is-invalid'), { once: true }); }
    } finally { btn.disabled = false; }
  });
}

bind($('#login-form'), async (d) => {
  try {
    const r = await api('POST', '/portal/login', { email: d.email, password: d.password });
    portalToken.set(r.token);
    enter(r.patient);
  } catch (e) {
    // Al 4.º intento fallido la cuenta se bloquea y llega un código al correo: se pide aquí mismo.
    if (e.code === 'ACCOUNT_LOCKED') codeReset({ email: d.email, sentTo: e.data.codeSentTo, message: e.message, locked: true });
    throw e;
  }
});

$('#forgot-btn')?.addEventListener('click', () => codeReset({ email: $('#login-form').elements.email.value.trim(), ask: true }));

/**
 * Recuperar la contraseña con el código de 6 dígitos enviado al correo.
 * Si `ask` es true primero pide el correo y envía el código.
 */
function codeReset({ email = '', sentTo = '', message = '', locked = false, ask = false } = {}) {
  openModal(locked ? 'Tu cuenta se bloqueó' : 'Recuperar contraseña', `
    <form class="form code-flow" novalidate>
      <div class="code-msg ${locked ? 'code-msg--bad' : ''}" data-step-msg>${esc(message || (ask
        ? 'Escribe el correo de tu cuenta y te enviaremos un código de 6 dígitos para crear una nueva contraseña.'
        : 'Te enviamos un código de 6 dígitos a tu correo.'))}</div>
      <label>Correo de tu cuenta <input type="email" name="email" value="${esc(email)}" autocomplete="email" required ${ask ? 'data-autofocus' : 'readonly'} /></label>
      <div data-step="send" ${ask ? '' : 'hidden'}><button type="button" class="btn btn--brand btn--block" data-send>Enviarme el código</button></div>
      <div data-step="code" ${ask ? 'hidden' : ''} class="form">
        <label>Código de 6 dígitos ${sentTo ? `<span class="small muted">(enviado a ${esc(sentTo)})</span>` : ''}
          <input name="code" class="code-input" inputmode="numeric" autocomplete="one-time-code" maxlength="6" placeholder="••••••" ${ask ? '' : 'data-autofocus'} /></label>
        <label>Nueva contraseña <input type="password" name="password" autocomplete="new-password" placeholder="Mín. 8, con mayúscula, minúscula y número" /></label>
        <label>Repite la contraseña <input type="password" name="confirm" autocomplete="new-password" /></label>
        <div class="form-msg" role="alert"></div>
        <button class="btn btn--gold btn--block" type="submit">Cambiar contraseña y entrar</button>
        <p class="small muted">¿No llegó? Revisa spam o <button type="button" class="link-btn" data-resend>reenvía el código</button>. Vence en 15 minutos.</p>
      </div>
    </form>`, (root, close) => {
    const form = root.querySelector('form');
    const msg = form.querySelector('.form-msg');
    const stepMsg = form.querySelector('[data-step-msg]');
    form.code.addEventListener('input', () => { form.code.value = form.code.value.replace(/\D/g, '').slice(0, 6); });
    let wait = 0;
    const send = async () => {
      if (Date.now() < wait) { stepMsg.textContent = 'Espera un minuto antes de pedir otro código.'; return; }
      const em = form.email.value.trim();
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(em)) { stepMsg.textContent = 'Escribe un correo válido.'; form.email.focus(); return; }
      try {
        const r = await api('POST', '/portal/recover', { email: em });
        wait = Date.now() + 60000;
        stepMsg.className = 'code-msg'; stepMsg.textContent = r.message;
        form.email.readOnly = true;
        form.querySelector('[data-step="send"]').hidden = true;
        form.querySelector('[data-step="code"]').hidden = false;
        form.code.focus();
      } catch (e) { stepMsg.textContent = e.message; }
    };
    form.querySelector('[data-send]').addEventListener('click', send);
    form.querySelector('[data-resend]').addEventListener('click', send);
    if (!ask) wait = Date.now() + 60000;
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      msg.className = 'form-msg'; msg.textContent = '';
      if (!/^\d{6}$/.test(form.code.value)) { msg.textContent = 'Escribe los 6 dígitos del código.'; form.code.focus(); return; }
      if (form.password.value !== form.confirm.value) { msg.textContent = 'Las contraseñas no coinciden.'; return; }
      const btn = form.querySelector('[type=submit]'); btn.disabled = true;
      try {
        await api('POST', '/portal/reset-code', { email: form.email.value.trim(), code: form.code.value, password: form.password.value });
        const r = await api('POST', '/portal/login', { email: form.email.value.trim(), password: form.password.value });
        close();
        portalToken.set(r.token);
        toast('Contraseña actualizada. ¡Bienvenido(a) de nuevo!', 'ok');
        enter(r.patient);
      } catch (err) {
        msg.textContent = err.message;
        if (err.code === 'CODE_INVALID') form.code.select();
      } finally { btn.disabled = false; }
    });
  });
}

bind($('#register-form'), async (d, form) => {
  if (!form.consent.checked) throw new Error('Debes aceptar el tratamiento de tus datos personales.');
  delete d.consent;
  const r = await api('POST', '/portal/register', d);
  portalToken.set(r.token);
  await enter(r.patient);
  welcome(r.patient, r.notified || []);                              // alerta de bienvenida inmediata
});

/* ─────────── Autocompletado por DNI en el registro ─────────── */
(function wireDni() {
  const form = $('#register-form');
  const dni = form.elements.dni;
  const name = form.elements.full_name;
  const msg = $('[data-dni-msg]', form);
  let last = '';
  let timer;
  const fill = (r) => {
    dni.value = r.dni; name.value = r.full_name;
    name.classList.add('autofilled'); setTimeout(() => name.classList.remove('autofilled'), 1600);
    msg.textContent = `✓ ${r.random ? 'DNI de prueba asignado' : 'Nombre completado'} · ${r.source}`;
  };
  const lookup = async () => {
    const v = dni.value.trim();
    if (!/^\d{8}$/.test(v) || v === last) return;
    last = v; msg.textContent = 'Buscando tu nombre…';
    try { fill(await api('GET', `/public/dni/${v}`)); } catch (e) {
      msg.textContent = e.code === 'DNI_LOOKUP_DISABLED' ? '' : e.message;
      if (e.code === 'DNI_LOOKUP_DISABLED') $('[data-dni-random]', form).hidden = true;
    }
  };
  dni.addEventListener('input', () => { clearTimeout(timer); timer = setTimeout(lookup, 350); });
  // Con el proveedor real (RENIEC) no se asignan DNI aleatorios: el botón se oculta.
  api('GET', '/public/dni-info').then((i) => { if (!i.random) $('[data-dni-random]', form).hidden = true; }).catch(() => {});
  $('[data-dni-random]', form).addEventListener('click', async (e) => {
    e.target.disabled = true;
    try { const r = await api('GET', '/public/dni-aleatorio'); last = r.dni; fill(r); } catch (err) {
      msg.textContent = err.message;
      if (err.code === 'DNI_LOOKUP_DISABLED') e.target.hidden = true;
    } finally { e.target.disabled = false; }
  });
}());

/** Mensaje de bienvenida que aparece apenas termina el registro. */
function welcome(me, notified) {
  const where = notified.filter((n) => n.channel === 'email').map((n) => `✉️ correo <b>${esc(n.destination)}</b>${n.real ? '' : ' <span class="chip chip--muted">modo demostración</span>'}`);
  openModal('¡Bienvenida/o a Respira Belleza!', `<div class="welcome">
      <div class="welcome__icon" aria-hidden="true">🎉</div>
      <h3>¡Hola, ${esc(me.full_name.split(' ')[0])}! Tu cuenta está lista.</h3>
      <p>Desde ahora puedes:</p>
      <ul class="checks">
        <li>Reservar tus citas en línea con horarios reales de la clínica.</li>
        <li>Revisar y cancelar tus citas hasta 2 horas antes.</li>
        <li>Recibir la confirmación de cada cita por correo.</li>
        <li>Ver nuestras <a href="/recursos">guías y presentaciones</a> para pacientes.</li>
      </ul>
      ${where.length ? `<p class="small">Te enviamos un mensaje de bienvenida por ${where.join(' y ')}.</p>` : ''}
      <div class="wizard__foot"><a class="btn btn--line" href="/recursos">Ver guías</a>
        <button class="btn btn--gold" data-close data-autofocus>Reservar mi primera cita</button></div></div>`);
}

$$('#auth [data-tab]').forEach((b) => b.addEventListener('click', () => switchTab(b.dataset.tab)));

/* ════════════════ Portal ════════════════ */
async function enter(me) {
  S.me = me;
  $('#auth').hidden = true;
  $('#portal').hidden = false;
  $('#me-avatar').textContent = initials(me.full_name);
  $('#me-name').textContent = me.full_name;
  $('#me-email').textContent = me.email;
  $('#page-title').textContent = `Hola, ${me.full_name.split(' ')[0]}`;
  $('#page-lead').textContent = 'Desde aquí reservas, revisas y cancelas tus citas.';
  [S.treatments, S.doctors] = await Promise.all([api('GET', '/public/treatments'), api('GET', '/portal/doctors', null, true)]);
  const preT = Number(new URLSearchParams(location.search).get('t'));
  if (preT && S.treatments.some((t) => t.id === preT)) S.pick = { treatment: preT };
  go(['#citas', '#datos', '#avisos'].includes(location.hash) ? location.hash.slice(1) : 'reservar');
}

function go(view) {
  $$('.portal__nav [data-view]').forEach((b) => b.classList.toggle('is-active', b.dataset.view === view));
  history.replaceState(null, '', `${location.pathname}${location.search}#${view}`);
  ({ reservar: renderWizard, citas: renderAppointments, avisos: renderNotices, datos: renderData })[view]();
}

$$('.portal__nav [data-view]').forEach((b) => b.addEventListener('click', () => go(b.dataset.view)));
$('[data-logout]').addEventListener('click', () => {
  portalToken.set(null);
  S.me = null; S.pick = {};
  history.replaceState(null, '', location.pathname);
  toast('Sesión cerrada');
  showAuth();
});

/* ─────────── Asistente de reserva ─────────── */
function stepIndex() {
  const p = S.pick;
  if (!p.treatment) return 0;
  if (!p.doctor) return 1;
  if (!p.time) return 2;
  return 3;
}

async function renderWizard() {
  const el = $('#portal-view');
  const i = stepIndex();
  const labels = ['1. Tratamiento', '2. Especialista', '3. Día y hora', '4. Confirmar'];
  const head = `<h2>Reservar cita</h2><div class="wizard__steps">${labels.map((l, k) =>
    `<span class="${k < i ? 'is-done' : k === i ? 'is-current' : ''}">${l}</span>`).join('')}</div>`;
  const t = S.treatments.find((x) => x.id === S.pick.treatment);
  const d = S.doctors.find((x) => x.id === S.pick.doctor);

  if (i === 0) {
    el.innerHTML = `${head}<p class="muted">¿Qué necesitas? Elige un tratamiento.</p>
      <div class="options">${S.treatments.map((x) => `<button class="option" data-t="${x.id}">
        <b>${esc(x.name)}</b><span>${esc(AREA[x.area])} · ${x.duration_min} min · ${money(x.price)}</span></button>`).join('')}</div>`;
    $$('[data-t]', el).forEach((b) => b.addEventListener('click', () => { S.pick = { treatment: Number(b.dataset.t) }; renderWizard(); }));
    return;
  }
  if (i === 1) {
    el.innerHTML = `${head}${pickedTreatment(t)}<p class="muted">Elige con quién quieres atenderte.</p>
      <div class="options">${S.doctors.map((x) => `<button class="option" data-d="${x.id}"><b>${esc(x.full_name)}</b><span>${esc(x.specialty)}</span></button>`).join('')}</div>
      <div class="wizard__foot"><button class="btn btn--line btn--sm" data-back>← Cambiar tratamiento</button></div>`;
    $$('[data-d]', el).forEach((b) => b.addEventListener('click', () => { S.pick.doctor = Number(b.dataset.d); S.pick.date = null; renderWizard(); }));
    $('[data-back]', el).addEventListener('click', () => { S.pick = {}; renderWizard(); });
    return;
  }
  if (i === 2) {
    const today = limaToday();
    S.pick.date ??= today;
    const days = Array.from({ length: 21 }, (_, k) => addDays(today, k));
    el.innerHTML = `${head}${pickedTreatment(t)}
      <p><b>${esc(d.full_name)}</b> · <span class="muted">${esc(d.specialty)}</span></p>
      <div class="days">${days.map((x) => {
        const dt = new Date(`${x}T12:00:00Z`);
        return `<button class="day ${x === S.pick.date ? 'is-selected' : ''}" data-day="${x}" ${dt.getUTCDay() === 0 ? 'disabled title="Domingo: cerrado"' : ''}>
          <small>${DAYS[dt.getUTCDay()]}</small><b>${dt.getUTCDate()}</b><small>${MONTHS[dt.getUTCMonth()]}</small></button>`;
      }).join('')}</div>
      <div id="slots"><div class="skeleton"></div></div>
      <div class="wizard__foot"><button class="btn btn--line btn--sm" data-back>← Cambiar especialista</button></div>`;
    $$('[data-day]', el).forEach((b) => b.addEventListener('click', () => { S.pick.date = b.dataset.day; renderWizard(); }));
    $('[data-back]', el).addEventListener('click', () => { S.pick.doctor = null; renderWizard(); });
    try {
      const r = await api('GET', `/portal/slots?treatmentId=${t.id}&doctorId=${d.id}&date=${S.pick.date}`, null, true);
      $('#slots').innerHTML = r.slots.length
        ? `<p class="muted">Horarios libres el <b>${esc(fmtLong(r.date))}</b>:</p><div class="slots">${r.slots.map((s) => `<button class="slot" data-time="${s}">${s}</button>`).join('')}</div>`
        : `<div class="empty">No hay horarios libres este día. Prueba con otra fecha o especialista.</div>`;
      $$('[data-time]', el).forEach((b) => b.addEventListener('click', () => { S.pick.time = b.dataset.time; renderWizard(); }));
    } catch (err) { $('#slots').innerHTML = `<div class="alert alert--bad">${esc(err.message)}</div>`; }
    return;
  }
  // Confirmación
  const [h, m] = S.pick.time.split(':').map(Number);
  const endMin = h * 60 + m + t.duration_min;
  const end = `${String(Math.floor(endMin / 60)).padStart(2, '0')}:${String(endMin % 60).padStart(2, '0')}`;
  el.innerHTML = `${head}
    <div class="summary">
      <div><span>Tratamiento</span><b>${esc(t.name)}</b></div>
      <div><span>Especialista</span><b>${esc(d.full_name)}</b></div>
      <div><span>Fecha</span><b>${esc(fmtLong(S.pick.date))}</b></div>
      <div><span>Hora</span><b>${S.pick.time} – ${end}</b></div>
      <div><span>Precio referencial</span><b>${money(t.price)}</b></div>
    </div>
    ${t.requirements ? `<p class="req">📋 Indicaciones: ${esc(t.requirements)}</p>` : ''}
    <div class="form-msg" role="alert"></div>
    <div class="wizard__foot"><button class="btn btn--line btn--sm" data-back>← Cambiar horario</button>
      <button class="btn btn--gold" data-confirm>Confirmar reserva</button></div>`;
  $('[data-back]', el).addEventListener('click', () => { S.pick.time = null; renderWizard(); });
  $('[data-confirm]', el).addEventListener('click', async (e) => {
    e.target.disabled = true;
    try {
      const appt = await api('POST', '/portal/appointments', { treatment_id: t.id, doctor_id: d.id, date: S.pick.date, time: S.pick.time }, true);
      const pick = { ...S.pick };
      S.pick = {};
      history.replaceState(null, '', location.pathname);
      go('citas');
      confirmation(appt, t, d, pick, end);
    } catch (err) {
      $('.form-msg', el).textContent = err.message;
      e.target.disabled = false;
      if (err.status === 409) { S.pick.time = null; setTimeout(renderWizard, 1800); }
    }
  });
}

const pickedTreatment = (t) => `<div class="tcard__top"><img src="${AREA_IMG[t.area]}" alt="" width="64" height="48" />
  <div><span class="chip">${esc(AREA[t.area])}</span><h3>${esc(t.name)}</h3><span class="small muted">${t.duration_min} min · ${money(t.price)}</span></div></div><hr />`;

/** Confirmación inmediata con los avisos enviados y las acciones disponibles. */
async function confirmation(appt, t, d, pick, end) {
  await new Promise((r) => setTimeout(r, 600));                       // los avisos se envían tras confirmar
  const notices = (await api('GET', '/portal/notifications', null, true).catch(() => []))
    .filter((n) => n.kind === 'cita_confirmada' && n.body.includes(`#${appt.id}`));
  const fmt = (ymd, hm) => `${ymd.replaceAll('-', '')}T${hm.replace(':', '')}00`;
  const gcal = `https://calendar.google.com/calendar/render?action=TEMPLATE&text=${encodeURIComponent(`${t.name} · Respira Belleza`)}`
    + `&dates=${fmt(pick.date, pick.time)}/${fmt(pick.date, end)}&ctz=America/Lima`
    + `&details=${encodeURIComponent(`Especialista: ${d.full_name}. Cita #${appt.id}. Cancela o reprograma en ${location.origin}/mi-cuenta#citas`)}`;
  const st = { enviado: ['Enviado', 'chip--ok'], simulado: ['Modo demostración', 'chip--muted'], pendiente: ['Enviando…', 'chip--warn'], error: ['No se pudo enviar', 'chip--bad'] };
  openModal('¡Cita reservada!', `<div class="welcome">
      <div class="welcome__icon" aria-hidden="true">✅</div>
      <h3>${esc(t.name)}</h3>
      <p><b>${esc(fmtLong(pick.date))}</b> · ${pick.time} – ${end}<br>${esc(d.full_name)} · cita #${appt.id}</p>
      ${notices.length ? `<div class="notices">${notices.map((n) => `<div>✉️ Correo a <b>${esc(n.destination)}</b>
        <span class="chip ${st[n.status][1]}">${st[n.status][0]}</span></div>`).join('')}</div>`
        : '<p class="small muted">Agrega tu correo en recepción para recibir las confirmaciones.</p>'}
      <h4>Lo que puedes hacer ahora</h4>
      <div class="actions-grid">
        <a class="btn btn--line btn--sm" href="${gcal}" target="_blank" rel="noopener">📅 Agregar a Google Calendar</a>
        <button class="btn btn--line btn--sm" data-close>🗂️ Ver o cancelar en «Mis citas»</button>
        <button class="btn btn--line btn--sm" data-again>➕ Reservar otra cita</button>
      </div>
      ${t.requirements ? `<p class="req">📋 Indicaciones previas: ${esc(t.requirements)}</p>` : ''}
      <p class="small muted">Puedes cancelar en línea hasta 2 horas antes. Llega 10 minutos antes con tu DNI.</p>
      <button class="btn btn--gold" data-close data-autofocus>Listo</button></div>`,
  (root, close) => root.querySelector('[data-again]').addEventListener('click', () => { close(); go('reservar'); }));
}

/* ─────────── Mis avisos ─────────── */
async function renderNotices() {
  const el = $('#portal-view');
  el.innerHTML = '<h2>Mis avisos</h2><div class="skeleton"></div>';
  const list = await api('GET', '/portal/notifications', null, true);
  const KIND = { bienvenida: '👋 Bienvenida', cita_confirmada: '✅ Cita confirmada', cita_cancelada: '❌ Cita cancelada' };
  const ST = { enviado: ['Enviado', 'chip--ok'], simulado: ['Modo demostración', 'chip--muted'], pendiente: ['Enviando…', 'chip--warn'], error: ['No enviado', 'chip--bad'] };
  el.innerHTML = `<h2>Mis avisos</h2>
    <p class="muted small">Copia de los correos que la clínica te envió.</p>
    ${list.map((n) => `<details class="notice">
      <summary><span>${KIND[n.kind] || esc(n.kind)}</span><span class="small muted">${n.channel === 'email' ? '✉️' : '🗂'} ${esc(n.destination || '')}</span>
        <span class="chip ${ST[n.status][1]}">${ST[n.status][0]}</span>
        <span class="small muted">${new Date(n.created_at).toLocaleString('es-PE', { dateStyle: 'medium', timeStyle: 'short' })}</span></summary>
      <pre>${esc(n.body)}</pre></details>`).join('') || '<div class="empty">Aún no tienes avisos.</div>'}`;
}

/* ─────────── Mis citas ─────────── */
async function renderAppointments() {
  const el = $('#portal-view');
  el.innerHTML = '<h2>Mis citas</h2><div class="skeleton"></div>';
  const list = await api('GET', '/portal/appointments', null, true);
  const next = list.filter((a) => a.upcoming).reverse();
  const past = list.filter((a) => !a.upcoming);
  const row = (a) => {
    const [date, time] = a.start_at.split('T');
    const dt = new Date(`${date}T12:00:00Z`);
    const [label, cls] = STATUS[a.status] || [a.status, 'chip'];
    return `<div class="appt">
      <div class="appt__date"><small>${DAYS[dt.getUTCDay()]}</small><b>${dt.getUTCDate()}</b><small>${MONTHS[dt.getUTCMonth()]}</small></div>
      <div><h3>${esc(a.service)}</h3><div class="small muted">${time} · ${esc(a.doctor_name)} · ${esc(a.doctor_specialty)}</div>
        <div><span class="${cls}">${label}</span> ${a.source === 'web' ? '<span class="chip chip--muted">Reservada en línea</span>' : ''}</div></div>
      <div>${a.can_cancel ? `<button class="btn btn--line btn--sm" data-cancel="${a.id}">Cancelar</button>` : ''}</div></div>`;
  };
  el.innerHTML = `<div class="section__head"><h2>Mis citas</h2><button class="btn btn--gold btn--sm" data-new>+ Nueva reserva</button></div>
    <h3>Próximas</h3>${next.map(row).join('') || '<div class="empty">No tienes citas próximas.</div>'}
    <h3 class="muted">Historial</h3>${past.map(row).join('') || '<p class="muted small">Aún no tienes historial.</p>'}
    <p class="small muted">${esc(S.me.policy)}.</p>`;
  $('[data-new]', el).addEventListener('click', () => { S.pick = {}; go('reservar'); });
  $$('[data-cancel]', el).forEach((b) => b.addEventListener('click', async () => {
    if (!confirm('¿Seguro que quieres cancelar esta cita?')) return;
    try { await api('POST', `/portal/appointments/${b.dataset.cancel}/cancel`, null, true); toast('Cita cancelada', 'ok'); renderAppointments(); } catch (err) { toast(err.message, 'bad'); }
  }));
}

/* ─────────── Mis datos ─────────── */
function renderData() {
  const m = S.me;
  $('#portal-view').innerHTML = `<h2>Mis datos</h2>
    <div class="summary">
      <div><span>Nombre</span><b>${esc(m.full_name)}</b></div>
      <div><span>Documento</span><b>${esc(m.dni)}</b></div>
      <div><span>Correo</span><b>${esc(m.email)}</b></div>
      <div><span>Celular</span><b>${esc(m.phone || '—')}</b></div>
      <div><span>Fecha de nacimiento</span><b>${esc(m.birth_date || '—')}</b></div>
    </div>
    <p class="small muted">Para corregir tus datos acércate a recepción: así protegemos tu historia clínica.</p>`;
}

/* ════════════════ Arranque ════════════════ */
if (portalToken.get()) {
  try { enter(await api('GET', '/portal/me', null, true)); } catch { portalToken.set(null); showAuth(); }
} else {
  showAuth(location.hash === '#registro' ? 'register' : 'login');
}
