/**
 * @file views/appointments.js
 * @description Agenda de citas con experiencia tipo calendario (estilo Google Calendar).
 *
 * Funciones:
 *   - Vistas Día / Semana / Mes / Agenda (lista), botón "Hoy" y navegación ‹ ›.
 *   - Mini calendario lateral, filtro por médico con colores (checkbox).
 *   - Crear cita haciendo clic o ARRASTRANDO sobre un hueco de la rejilla horaria.
 *   - Mover citas arrastrándolas (también a otro día) y cambiar su duración
 *     estirando el borde inferior. En la vista Mes se arrastran entre días.
 *   - Tarjeta emergente de detalle: editar, eliminar, cambiar estado.
 *   - "Deshacer" tras mover o eliminar (snackbar), búsqueda y línea de hora actual.
 *   - Atajos de teclado: D/W/M/A vistas, T hoy, J/K o N/P avanzar/retroceder,
 *     C crear, G ir a fecha, / buscar, ? ayuda, Esc cerrar.
 *
 * Diseño: las fechas de cita son "flotantes" (hora local de la clínica,
 * 'YYYY-MM-DDTHH:MM'), por lo que se manipulan como texto/minutos y no se
 * convierten de zona horaria. Toda la validación real (cruces de horario,
 * permisos) la hace el servidor; si rechaza un cambio, la vista se recarga.
 *
 * CSP: no se usan atributos style="" en el HTML; las posiciones se aplican por
 * JavaScript leyendo el atributo data-css (ver applyCss).
 */
import { api } from '../api.js';
import { esc, toast, modal, bindForm, todayLocal, STATUS_LABEL, STATUS_BADGE } from '../ui.js';

/* ═══════════════════════════ Constantes ═══════════════════════════ */
const HOUR_PX = 48;          // alto de una hora en la rejilla
const SNAP = 15;             // los arrastres se ajustan a bloques de 15 min
const DEFAULT_MIN = 30;      // duración por defecto de una cita nueva
const DAY_END = 24 * 60 - 1; // 23:59
const VIEWS = { day: 'Día', week: 'Semana', month: 'Mes', agenda: 'Agenda' };
const VIEW_KEYS = { d: 'day', w: 'week', m: 'month', a: 'agenda' };
const COLORS = ['#216e88', '#e0942a', '#c2547a', '#4f8a3c', '#7b5ea7', '#2b8fc4', '#b8433a', '#8a7a2e'];
const DOW_SHORT = ['LUN', 'MAR', 'MIÉ', 'JUE', 'VIE', 'SÁB', 'DOM'];
const DOW_MINI = ['L', 'M', 'M', 'J', 'V', 'S', 'D'];
const DOW_LONG = ['domingo', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado'];
const MONTHS = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto',
  'septiembre', 'octubre', 'noviembre', 'diciembre'];
const isOpen = (e) => !['atendida', 'cancelada'].includes(e.status);

/* ═══════════════════════════ Utilidades de fecha ═══════════════════════════ */
const pad = (n) => String(n).padStart(2, '0');
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
const parseD = (s) => { const [y, m, d] = s.slice(0, 10).split('-').map(Number); return new Date(y, m - 1, d); };
const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const addDays = (d, n) => { const x = new Date(d); x.setDate(x.getDate() + n); return x; };
const startOfWeek = (d) => addDays(d, -((d.getDay() + 6) % 7)); // semana inicia en lunes
const minutesOf = (s) => Number(s.slice(11, 13)) * 60 + Number(s.slice(14, 16));
const toStamp = (date, mins) => { const m = clamp(mins, 0, DAY_END); return `${date}T${pad(Math.floor(m / 60))}:${pad(m % 60)}`; };
const toHHMM = (mins) => toStamp('x', mins).slice(2);
const nowMinutes = () => {
  const t = new Date().toLocaleTimeString('en-GB', { timeZone: 'America/Lima', hour: '2-digit', minute: '2-digit', hour12: false });
  return Number(t.slice(0, 2)) * 60 + Number(t.slice(3, 5));
};
/** "10 a. m." / "10:30 a. m." (formato usado en Perú). */
const fmtTime = (mins) => {
  const h = Math.floor(mins / 60) % 24; const m = mins % 60;
  return `${h % 12 || 12}${m ? ':' + pad(m) : ''} ${h < 12 ? 'a. m.' : 'p. m.'}`;
};
const fmtRange = (s, e) => `${fmtTime(s)} – ${fmtTime(e)}`;
const longDate = (d) => `${DOW_LONG[d.getDay()]}, ${d.getDate()} de ${MONTHS[d.getMonth()]}`;
const norm = (s) => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();

/** Aplica estilos dinámicos guardados en data-css (compatible con la CSP). */
function applyCss(root) {
  const nodes = [...root.querySelectorAll('[data-css]')];
  if (root.dataset?.css) nodes.push(root);
  nodes.forEach((n) => { n.style.cssText += `;${n.dataset.css}`; });
}

/** Preferencias del usuario (vista, médicos ocultos). */
const prefs = {
  get(k, def) { try { const v = localStorage.getItem(`rb_cal_${k}`); return v === null ? def : JSON.parse(v); } catch { return def; } },
  set(k, v) { try { localStorage.setItem(`rb_cal_${k}`, JSON.stringify(v)); } catch { /* sin almacenamiento */ } },
};

/* ═══════════════════════════ Estado del módulo ═══════════════════════════ */
const S = {};
let nowTimer = null;

/* ═══════════════════════════ Punto de entrada ═══════════════════════════ */
export async function render(el, session) {
  el.classList.add('view--flush');
  const narrow = matchMedia('(max-width: 900px)').matches;
  Object.assign(S, {
    session,
    manage: session.can('appointments:manage'),
    canStatus: session.can('appointments:status') || session.can('appointments:manage'),
    view: prefs.get('view', narrow ? 'day' : 'week'),
    date: parseD(todayLocal()),
    q: '',
    events: [],
    hidden: new Set(prefs.get('hidden', [])),
    scrollTop: null,
  });
  if (!VIEWS[S.view]) S.view = 'week';
  S.mini = new Date(S.date.getFullYear(), S.date.getMonth(), 1);

  const [doctors, patients, treatments] = await Promise.all([
    api.get('/doctors'),
    S.manage ? api.get('/patients') : Promise.resolve([]),
    S.manage ? api.get('/treatments').catch(() => []) : Promise.resolve([]),
  ]);
  S.treatments = treatments;   // catálogo de servicios (módulo EstéticaPlus)
  // Color estable por médico (según su posición en la lista completa)
  const colored = doctors.map((d, i) => ({ ...d, color: COLORS[i % COLORS.length] }));
  S.doctors = session.user.role === 'medico' ? colored.filter((d) => d.id === session.user.id) : colored;
  S.colorOf = Object.fromEntries(colored.map((d) => [d.id, d.color]));
  S.patients = patients;

  el.innerHTML = `
    <div class="gcal" id="gcal">
      <aside class="gcal__side">
        ${S.manage ? `<button class="gcreate" data-create><span class="gcreate__plus">+</span>Crear</button>` : ''}
        <div class="mini" id="mini"></div>
        <div class="cals">
          <div class="cals__h">Médicos</div>
          ${S.doctors.map((d) => `
            <label class="cals__item">
              <input type="checkbox" data-doc="${d.id}" ${S.hidden.has(d.id) ? '' : 'checked'} />
              <span class="cals__box" data-css="--c:${d.color}"></span>
              <span class="cals__name">${esc(d.full_name)}</span>
            </label>`).join('') || '<div class="small muted">Sin médicos activos</div>'}
        </div>
        <div class="legend">
          <div class="cals__h">Estados</div>
          <div class="legend__i"><span class="lg lg--solid"></span>Programada / confirmada</div>
          <div class="legend__i"><span class="lg lg--done"></span>Atendida / no asistió</div>
          <div class="legend__i"><span class="lg lg--cancel"></span>Cancelada</div>
        </div>
        <button class="link-btn" data-help>⌨ Atajos de teclado</button>
      </aside>
      <section class="gcal__main">
        <header class="gbar">
          <button class="gbtn-icon" data-side title="Mostrar u ocultar calendarios" aria-label="Mostrar u ocultar panel de calendarios">🗓</button>
          <button class="gbtn" data-today title="Hoy (T)">Hoy</button>
          <button class="gbtn-icon" data-nav="-1" title="Anterior (K)" aria-label="Anterior">‹</button>
          <button class="gbtn-icon" data-nav="1" title="Siguiente (J)" aria-label="Siguiente">›</button>
          <h2 class="gbar__title" id="gtitle"></h2>
          <input class="gsearch" id="gsearch" type="search" placeholder="Buscar paciente, servicio o DNI" aria-label="Buscar" />
          <select class="gsel" id="gview" aria-label="Vista">
            ${Object.entries(VIEWS).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}
          </select>
        </header>
        <div class="gcal__body" id="gbody"></div>
      </section>
    </div>`;

  S.root = el.querySelector('#gcal');
  S.body = el.querySelector('#gbody');
  applyCss(S.root);
  bindChrome();
  await load();

  // Línea de "ahora": se actualiza cada minuto mientras la vista exista.
  clearInterval(nowTimer);
  nowTimer = setInterval(() => {
    if (!document.body.contains(S.root)) return clearInterval(nowTimer);
    const line = S.root.querySelector('.nowline');
    if (line) line.style.top = `${(nowMinutes() * HOUR_PX) / 60}px`;
  }, 60000);
}

/* ═══════════════════════════ Navegación y carga ═══════════════════════════ */

/** Días visibles según la vista actual. */
function range() {
  const d = S.date;
  if (S.view === 'day') return [d];
  if (S.view === 'week') { const s = startOfWeek(d); return Array.from({ length: 7 }, (_, i) => addDays(s, i)); }
  if (S.view === 'month') {
    const s = startOfWeek(new Date(d.getFullYear(), d.getMonth(), 1));
    return Array.from({ length: 42 }, (_, i) => addDays(s, i));
  }
  return Array.from({ length: 31 }, (_, i) => addDays(d, i)); // agenda: próximos 30 días
}

function title(days) {
  const d = S.date; const a = days[0]; const b = days[days.length - 1];
  const narrow = matchMedia('(max-width: 900px)').matches; // en celular, títulos cortos
  if (S.view === 'day') {
    return narrow ? `${d.getDate()} ${MONTHS[d.getMonth()].slice(0, 3)} ${d.getFullYear()}`
      : `${d.getDate()} de ${MONTHS[d.getMonth()]} de ${d.getFullYear()}`;
  }
  if (narrow && S.view !== 'agenda') return `${MONTHS[d.getMonth()]} ${d.getFullYear()}`;
  if (S.view === 'month') return `${MONTHS[d.getMonth()]} de ${d.getFullYear()}`;
  if (a.getMonth() === b.getMonth()) return `${MONTHS[a.getMonth()]} de ${a.getFullYear()}`;
  const sh = (x) => MONTHS[x.getMonth()].slice(0, 3);
  return a.getFullYear() === b.getFullYear()
    ? `${sh(a)} – ${sh(b)} ${b.getFullYear()}` : `${sh(a)} ${a.getFullYear()} – ${sh(b)} ${b.getFullYear()}`;
}

async function load() {
  const days = range();
  try {
    S.events = await api.get('/appointments', { from: ymd(days[0]), to: ymd(days[days.length - 1]) });
  } catch (err) { toast(err.message, 'bad'); S.events = []; }
  draw();
}

function nav(dir) {
  const d = S.date;
  if (S.view === 'day') S.date = addDays(d, dir);
  else if (S.view === 'week' || S.view === 'agenda') S.date = addDays(d, 7 * dir);
  else S.date = new Date(d.getFullYear(), d.getMonth() + dir, 1);
  S.mini = new Date(S.date.getFullYear(), S.date.getMonth(), 1);
  load();
}

function goTo(dateStr, view) {
  S.date = parseD(dateStr);
  S.mini = new Date(S.date.getFullYear(), S.date.getMonth(), 1);
  if (view) setView(view, false);
  load();
}

function setView(v, reload = true) {
  if (!VIEWS[v]) return;
  S.view = v; prefs.set('view', v);
  S.root.querySelector('#gview').value = v;
  if (reload) load();
}

/** Citas visibles: médico no oculto + coincide con la búsqueda. */
function visible() {
  const q = norm(S.q);
  return S.events.filter((e) => !S.hidden.has(e.doctor_id)
    && (!q || norm(`${e.patient_name} ${e.patient_dni} ${e.service} ${e.doctor_name}`).includes(q)));
}

const byId = (id) => S.events.find((e) => e.id === Number(id));
const colorOf = (e) => S.colorOf[e.doctor_id] || '#216e88';
const stateCls = (e) => (e.status === 'cancelada' ? 'is-cancel' : ['atendida', 'no_asistio'].includes(e.status) ? 'is-done' : '');
const defaultDoctor = () => (S.doctors.find((d) => !S.hidden.has(d.id)) || S.doctors[0])?.id;

/* ═══════════════════════════ Dibujo ═══════════════════════════ */
function draw() {
  closePop();
  const days = range();
  const t = title(days);
  S.root.querySelector('#gtitle').textContent = t.charAt(0).toUpperCase() + t.slice(1);
  S.root.querySelector('#gview').value = S.view;
  drawMini(days);

  if (S.view === 'day' || S.view === 'week') S.body.innerHTML = drawTimeGrid(days);
  else if (S.view === 'month') S.body.innerHTML = drawMonth(days);
  else S.body.innerHTML = drawAgenda(days);
  applyCss(S.body);

  const sc = S.body.querySelector('.tg__scroll');
  if (sc) {
    sc.scrollTop = S.scrollTop ?? 7 * HOUR_PX; // primera vez: desde las 7 a. m.
    sc.addEventListener('scroll', () => { S.scrollTop = sc.scrollTop; });
    S.body.querySelector('.tg__cols').addEventListener('pointerdown', onGridDown);
  }
}

/* ─────────── Mini calendario ─────────── */
function drawMini(days) {
  const m = S.mini;
  const start = startOfWeek(new Date(m.getFullYear(), m.getMonth(), 1));
  const today = todayLocal();
  const sel = new Set(S.view === 'month' || S.view === 'agenda' ? [ymd(S.date)] : days.map(ymd));
  const withEv = new Set(S.events.map((e) => e.start_at.slice(0, 10)));
  S.root.querySelector('#mini').innerHTML = `
    <div class="mini__head"><span>${MONTHS[m.getMonth()]} ${m.getFullYear()}</span>
      <button class="gbtn-icon" data-mini="-1" aria-label="Mes anterior">‹</button>
      <button class="gbtn-icon" data-mini="1" aria-label="Mes siguiente">›</button></div>
    <div class="mini__grid">
      ${DOW_MINI.map((d) => `<span class="mini__dow">${d}</span>`).join('')}
      ${Array.from({ length: 42 }, (_, i) => {
        const d = addDays(start, i); const k = ymd(d);
        const cls = [d.getMonth() !== m.getMonth() && 'is-out', k === today && 'is-today', sel.has(k) && 'is-sel', withEv.has(k) && 'has-ev']
          .filter(Boolean).join(' ');
        return `<button class="mini__d ${cls}" data-goto="${k}">${d.getDate()}</button>`;
      }).join('')}
    </div>`;
}

/* ─────────── Vista Día / Semana (rejilla horaria) ─────────── */
function drawTimeGrid(days) {
  const today = todayLocal();
  const evs = visible();
  const head = days.map((d) => `
    <div class="tg__dh ${ymd(d) === today ? 'is-today' : ''}">
      <span>${DOW_SHORT[(d.getDay() + 6) % 7]}</span>
      <button class="tg__num" data-goto="${ymd(d)}" data-view="day" title="Ver día">${d.getDate()}</button>
    </div>`).join('');
  const hours = Array.from({ length: 24 }, (_, h) => `<div class="tg__hour"><span>${h ? fmtTime(h * 60) : ''}</span></div>`).join('');
  const cols = days.map((d) => {
    const k = ymd(d);
    const items = layout(evs.filter((e) => e.start_at.slice(0, 10) === k));
    return `<div class="tg__col ${k === today ? 'is-today' : ''}" data-date="${k}">
      ${items.map(eventHtml).join('')}
      ${k === today ? `<div class="nowline" data-css="top:${(nowMinutes() * HOUR_PX) / 60}px"></div>` : ''}
    </div>`;
  }).join('');
  return `<div class="tg" data-css="--n:${days.length}">
    <div class="tg__head"><div class="tg__gmt">GMT-05</div><div class="tg__days">${head}</div></div>
    <div class="tg__scroll"><div class="tg__body">
      <div class="tg__gutter">${hours}</div><div class="tg__cols">${cols}</div>
    </div></div>
  </div>`;
}

/**
 * Distribuye citas superpuestas en columnas (como Google Calendar):
 * agrupa las que se cruzan y asigna a cada una la primera columna libre.
 */
function layout(list) {
  const items = list.map((e) => {
    const s = minutesOf(e.start_at);
    return { e, s, en: Math.max(minutesOf(e.end_at), s + SNAP) };
  }).sort((a, b) => a.s - b.s || b.en - a.en);
  const out = []; let cluster = []; let clusterEnd = -1;
  const flush = () => {
    const cols = [];
    cluster.forEach((it) => {
      let c = cols.findIndex((end) => end <= it.s);
      if (c < 0) { c = cols.length; cols.push(0); }
      cols[c] = it.en; it.col = c;
    });
    cluster.forEach((it) => { it.ncol = cols.length; out.push(it); });
    cluster = []; clusterEnd = -1;
  };
  items.forEach((it) => {
    if (cluster.length && it.s >= clusterEnd) flush();
    cluster.push(it); clusterEnd = Math.max(clusterEnd, it.en);
  });
  if (cluster.length) flush();
  return out;
}

function eventHtml(it) {
  const { e, s, en } = it;
  const w = 100 / it.ncol; const short = en - s < 45;
  const css = `top:${(s * HOUR_PX) / 60}px;height:${Math.max(((en - s) * HOUR_PX) / 60 - 2, 18)}px;`
    + `left:calc(${it.col * w}% + 1px);width:calc(${w}% - 5px);--c:${colorOf(e)}`;
  return `<div class="ev ${stateCls(e)} ${short ? 'ev--short' : ''}" data-id="${e.id}" data-css="${css}"
      title="${esc(e.service)} · ${esc(e.patient_name)}">
    <div class="ev__t">${esc(e.service)}${short ? `<span class="ev__m">, ${fmtTime(s)}</span>` : ''}</div>
    ${short ? '' : `<div class="ev__m" data-range>${fmtRange(s, en)}</div><div class="ev__m">${esc(e.patient_name)}</div>`}
    ${S.manage && isOpen(e) ? '<div class="ev__rs" title="Arrastra para cambiar la duración"></div>' : ''}
  </div>`;
}

/* ─────────── Vista Mes ─────────── */
function drawMonth(days) {
  const month = S.date.getMonth(); const today = todayLocal();
  const by = {};
  visible().forEach((e) => { (by[e.start_at.slice(0, 10)] ||= []).push(e); });
  const MAX = 3;
  const cells = days.map((d) => {
    const k = ymd(d);
    const list = (by[k] || []).sort((a, b) => a.start_at.localeCompare(b.start_at));
    const shown = list.length > MAX ? list.slice(0, MAX - 1) : list;
    const label = d.getDate() === 1 ? `${d.getDate()} ${MONTHS[d.getMonth()].slice(0, 3)}` : d.getDate();
    return `<div class="mg__cell ${d.getMonth() !== month ? 'is-out' : ''} ${k === today ? 'is-today' : ''}" data-date="${k}">
      <button class="mg__num" data-goto="${k}" data-view="day">${label}</button>
      ${shown.map(chipHtml).join('')}
      ${list.length > shown.length ? `<button class="mg__more" data-more="${k}">${list.length - shown.length} más</button>` : ''}
    </div>`;
  }).join('');
  return `<div class="mg">
    <div class="mg__head">${DOW_SHORT.map((d) => `<div class="mg__dow">${d}</div>`).join('')}</div>
    <div class="mg__grid">${cells}</div></div>`;
}

const chipHtml = (e) => `
  <div class="chip ${stateCls(e)}" data-id="${e.id}" draggable="${S.manage && isOpen(e)}" data-css="--c:${colorOf(e)}"
       title="${esc(e.service)} · ${esc(e.patient_name)}">
    <i></i><span class="chip__t">${fmtTime(minutesOf(e.start_at))}</span><span class="chip__s">${esc(e.service)}</span>
  </div>`;

/* ─────────── Vista Agenda (lista) ─────────── */
function drawAgenda() {
  const today = todayLocal();
  const evs = visible().sort((a, b) => a.start_at.localeCompare(b.start_at));
  if (!evs.length) {
    return `<div class="ag"><div class="empty">${S.q ? 'Ninguna cita coincide con la búsqueda' : 'No hay citas en los próximos 30 días'}</div></div>`;
  }
  const groups = {};
  evs.forEach((e) => { (groups[e.start_at.slice(0, 10)] ||= []).push(e); });
  return `<div class="ag">${Object.entries(groups).map(([k, list]) => {
    const d = parseD(k);
    return `<div class="ag__day ${k === today ? 'is-today' : ''}">
      <div class="ag__date"><button class="ag__num" data-goto="${k}" data-view="day">${d.getDate()}</button>
        <span>${MONTHS[d.getMonth()].slice(0, 3)}, ${DOW_SHORT[(d.getDay() + 6) % 7].toLowerCase()}</span></div>
      <div class="ag__list">${list.map((e) => `
        <button class="ag__ev ${stateCls(e)}" data-id="${e.id}" data-css="--c:${colorOf(e)}">
          <i></i>
          <span class="ag__time">${fmtRange(minutesOf(e.start_at), minutesOf(e.end_at))}</span>
          <span class="ag__title"><b>${esc(e.service)}</b> · ${esc(e.patient_name)}</span>
          <span class="ag__doc">${esc(e.doctor_name)}</span>
          <span class="${STATUS_BADGE[e.status]}">${STATUS_LABEL[e.status]}</span>
        </button>`).join('')}</div>
    </div>`;
  }).join('')}</div>`;
}

/* ═══════════════════════════ Interacción ═══════════════════════════ */

/** Controles fijos: barra superior, panel lateral, delegación de clics y teclado. */
function bindChrome() {
  const root = S.root;
  root.querySelector('[data-today]').addEventListener('click', () => goTo(todayLocal()));
  root.querySelectorAll('[data-nav]').forEach((b) => b.addEventListener('click', () => nav(Number(b.dataset.nav))));
  root.querySelector('#gview').addEventListener('change', (e) => setView(e.target.value));
  root.querySelector('[data-side]').addEventListener('click', () => root.classList.toggle('side-toggled'));
  root.querySelector('[data-help]').addEventListener('click', showHelp);
  root.querySelector('[data-create]')?.addEventListener('click', (e) => quickCreateDefault(e.currentTarget.getBoundingClientRect()));

  const search = root.querySelector('#gsearch');
  let t;
  search.addEventListener('input', () => { clearTimeout(t); t = setTimeout(() => { S.q = search.value; draw(); }, 200); });
  search.addEventListener('keydown', (e) => { if (e.key === 'Enter') { S.q = search.value; setView('agenda'); } });

  // Filtro por médico
  root.querySelectorAll('[data-doc]').forEach((cb) => cb.addEventListener('change', () => {
    const id = Number(cb.dataset.doc);
    if (cb.checked) S.hidden.delete(id); else S.hidden.add(id);
    prefs.set('hidden', [...S.hidden]);
    draw();
  }));

  // Clics delegados (mini calendario, cabeceras, chips, agenda, "N más", celdas del mes)
  root.addEventListener('click', (e) => {
    const t2 = e.target;
    const mini = t2.closest('[data-mini]');
    if (mini) { S.mini = new Date(S.mini.getFullYear(), S.mini.getMonth() + Number(mini.dataset.mini), 1); return drawMini(range()); }
    const go = t2.closest('[data-goto]');
    if (go) {
      if (root.classList.contains('side-toggled') && go.closest('.gcal__side') && matchMedia('(max-width: 900px)').matches) {
        root.classList.remove('side-toggled');
      }
      return goTo(go.dataset.goto, go.dataset.view);
    }
    const more = t2.closest('[data-more]');
    if (more) return openDayList(more.dataset.more, more.closest('.mg__cell').getBoundingClientRect());
    const item = t2.closest('.chip, .ag__ev');
    if (item) return openDetail(byId(item.dataset.id), item.getBoundingClientRect());
    const cell = t2.closest('.mg__cell');
    if (cell && S.manage) {
      const s = 9 * 60;
      return openQuick({ date: cell.dataset.date, s, e: s + DEFAULT_MIN }, cell.getBoundingClientRect());
    }
  });

  // Arrastrar y soltar en la vista Mes
  root.addEventListener('dragstart', (e) => {
    const chip = e.target.closest?.('.chip');
    if (!chip) return;
    e.dataTransfer.setData('text/plain', chip.dataset.id);
    e.dataTransfer.effectAllowed = 'move';
    closePop();
  });
  root.addEventListener('dragover', (e) => {
    const cell = e.target.closest?.('.mg__cell');
    if (!cell) return;
    e.preventDefault();
    root.querySelectorAll('.mg__cell.is-drop').forEach((c) => c !== cell && c.classList.remove('is-drop'));
    cell.classList.add('is-drop');
  });
  root.addEventListener('drop', (e) => {
    const cell = e.target.closest?.('.mg__cell');
    if (!cell) return;
    e.preventDefault();
    cell.classList.remove('is-drop');
    const ev = byId(e.dataTransfer.getData('text/plain'));
    if (!ev || ev.start_at.slice(0, 10) === cell.dataset.date) return;
    reschedule(ev, cell.dataset.date, minutesOf(ev.start_at), minutesOf(ev.end_at));
  });

  document.removeEventListener('keydown', onKey);
  document.addEventListener('keydown', onKey);
}

/** Atajos de teclado (mismos que Google Calendar). */
function onKey(e) {
  if (!document.body.contains(S.root)) return document.removeEventListener('keydown', onKey);
  if (e.ctrlKey || e.metaKey || e.altKey) return;
  if (e.key === 'Escape') return closePop();
  if (e.target.closest('input, textarea, select') || document.querySelector('.modal-backdrop')) return;
  const k = e.key.toLowerCase();
  if (VIEW_KEYS[k]) setView(VIEW_KEYS[k]);
  else if (k === 't') goTo(todayLocal());
  else if (k === 'j' || k === 'n') nav(1);
  else if (k === 'k' || k === 'p') nav(-1);
  else if (k === 'c' && S.manage) quickCreateDefault();
  else if (k === 'g') goToDate();
  else if (k === '/') { e.preventDefault(); S.root.querySelector('#gsearch').focus(); }
  else if (e.key === '?') showHelp();
}

/* ─────────── Rejilla horaria: crear arrastrando, mover y estirar ─────────── */
function colAt(x) {
  return [...S.root.querySelectorAll('.tg__col')].find((c) => {
    const r = c.getBoundingClientRect(); return x >= r.left && x < r.right;
  });
}
const minAt = (col, y, fn = Math.round) =>
  clamp(fn(((y - col.getBoundingClientRect().top) / HOUR_PX) * 60 / SNAP) * SNAP, 0, 24 * 60);

function onGridDown(ev) {
  if (ev.button !== 0) return;
  const col = ev.target.closest('.tg__col');
  if (!col) return;
  closePop();
  const grid = ev.currentTarget;
  const touch = ev.pointerType === 'touch';
  const evEl = ev.target.closest('.ev');

  /* ── Sobre una cita: clic = detalle; arrastrar = mover; borde inferior = duración ── */
  if (evEl) {
    const e = byId(evEl.dataset.id);
    const resize = ev.target.classList.contains('ev__rs');
    const s0 = minutesOf(e.start_at); const e0 = Math.max(minutesOf(e.end_at), s0 + SNAP);
    const d0 = e.start_at.slice(0, 10);
    const grab = minAt(col, ev.clientY, Math.floor) - s0;
    const canDrag = S.manage && isOpen(e) && !touch;
    let moved = false; let ns = s0; let ne = e0; let nd = d0;
    const x0 = ev.clientX; const y0 = ev.clientY;
    if (canDrag) { ev.preventDefault(); grid.setPointerCapture(ev.pointerId); }

    const move = (m) => {
      if (!canDrag || (!moved && Math.hypot(m.clientX - x0, m.clientY - y0) < 5)) return;
      moved = true; evEl.classList.add('is-dragging');
      if (resize) {
        ne = clamp(minAt(col, m.clientY), s0 + SNAP, 24 * 60);
      } else {
        const c = colAt(m.clientX) || col; nd = c.dataset.date;
        const dur = e0 - s0;
        ns = clamp(Math.round((minAt(c, m.clientY, Math.floor) - grab) / SNAP) * SNAP, 0, 24 * 60 - dur);
        ne = ns + dur;
        if (evEl.parentElement !== c) c.append(evEl);
        evEl.style.left = '1px'; evEl.style.width = 'calc(100% - 5px)';
      }
      evEl.style.top = `${(ns * HOUR_PX) / 60}px`;
      evEl.style.height = `${Math.max(((ne - ns) * HOUR_PX) / 60 - 2, 18)}px`;
      const r = evEl.querySelector('[data-range]'); if (r) r.textContent = fmtRange(ns, ne);
    };
    const cleanup = () => {
      grid.removeEventListener('pointermove', move); grid.removeEventListener('pointerup', up);
      grid.removeEventListener('pointercancel', cancel);
    };
    // pointercancel = el navegador tomó el gesto (p. ej. desplazamiento táctil): no abrir nada.
    const cancel = () => { cleanup(); if (moved) draw(); };
    const up = () => {
      cleanup();
      if (!moved) return openDetail(e, evEl.getBoundingClientRect());
      if (ns === s0 && ne === e0 && nd === d0) return draw();
      reschedule(e, nd, ns, ne);
    };
    grid.addEventListener('pointermove', move); grid.addEventListener('pointerup', up);
    grid.addEventListener('pointercancel', cancel);
    return;
  }

  /* ── Sobre un hueco: clic = cita de 30 min; arrastrar = elegir el rango ── */
  if (!S.manage) return;
  const anchor = minAt(col, ev.clientY, Math.floor);
  const ghost = document.createElement('div');
  ghost.className = 'ev ev--ghost';
  col.append(ghost);
  let s = anchor; let en = Math.min(anchor + DEFAULT_MIN, 24 * 60); let dragged = false;
  const paint = () => {
    ghost.style.top = `${(s * HOUR_PX) / 60}px`;
    ghost.style.height = `${Math.max(((en - s) * HOUR_PX) / 60 - 2, 16)}px`;
    ghost.innerHTML = `<div class="ev__t">(Sin título)</div><div class="ev__m">${fmtRange(s, en)}</div>`;
  };
  paint();
  if (!touch) { ev.preventDefault(); grid.setPointerCapture(ev.pointerId); }
  const move = (m) => {
    if (touch) return;
    const cur = minAt(col, m.clientY);
    if (!dragged && Math.abs(cur - anchor) < SNAP) return;
    dragged = true;
    s = Math.min(anchor, cur); en = Math.max(anchor + SNAP, cur);
    if (cur < anchor) en = anchor + SNAP;
    paint();
  };
  const cleanup = () => {
    grid.removeEventListener('pointermove', move); grid.removeEventListener('pointerup', up);
    grid.removeEventListener('pointercancel', cancel);
  };
  const cancel = () => { cleanup(); ghost.remove(); };
  const up = () => {
    cleanup();
    openQuick({ date: col.dataset.date, s, e: en }, ghost.getBoundingClientRect(), () => ghost.remove());
  };
  grid.addEventListener('pointermove', move); grid.addEventListener('pointerup', up);
  grid.addEventListener('pointercancel', cancel);
}

/* ═══════════════════════════ Acciones contra la API ═══════════════════════════ */

/** Reprograma (mover/estirar) con opción de deshacer. */
async function reschedule(e, date, s, en) {
  const before = { doctor_id: e.doctor_id, start_at: e.start_at, end_at: e.end_at };
  try {
    await api.patch(`/appointments/${e.id}`, { doctor_id: e.doctor_id, start_at: toStamp(date, s), end_at: toStamp(date, en) });
    snackbar('Se reprogramó la cita', async () => { await api.patch(`/appointments/${e.id}`, before); await load(); });
  } catch (err) { toast(err.message, 'bad'); }
  await load();
}

/** Elimina con opción de deshacer (se vuelve a crear con los mismos datos). */
async function removeAppt(e) {
  try {
    await api.del(`/appointments/${e.id}`);
    snackbar('Se eliminó la cita', async () => {
      const r = await api.post('/appointments', {
        patient_id: e.patient_id, doctor_id: e.doctor_id, service: e.service,
        start_at: e.start_at, end_at: e.end_at, notes: e.notes,
      });
      if (e.status !== 'programada') await api.patch(`/appointments/${r.id}/status`, { status: e.status });
      await load();
    });
  } catch (err) { toast(err.message, 'bad'); }
  await load();
}

/** Mensaje inferior con botón "Deshacer" (como Google Calendar). */
function snackbar(msg, undo) {
  document.querySelector('.snack')?.remove();
  const s = document.createElement('div');
  s.className = 'snack'; s.setAttribute('role', 'status');
  s.innerHTML = `<span>${esc(msg)}</span>${undo ? '<button data-undo>Deshacer</button>' : ''}
    <button class="snack__x" aria-label="Cerrar">✕</button>`;
  document.body.append(s);
  const timer = setTimeout(() => s.remove(), 7000);
  s.querySelector('[data-undo]')?.addEventListener('click', async () => {
    clearTimeout(timer); s.remove();
    try { await undo(); snackbar('Acción deshecha'); } catch (err) { toast(err.message, 'bad'); }
  });
  s.querySelector('.snack__x').addEventListener('click', () => { clearTimeout(timer); s.remove(); });
}

/* ═══════════════════════════ Ventanas emergentes ═══════════════════════════ */
let popClose = null;
function closePop() { popClose?.(); popClose = null; }

/** Tarjeta flotante anclada a un rectángulo (a la derecha o izquierda del elemento). */
function popover(anchor, html, { onMount, onClose } = {}) {
  closePop();
  const p = document.createElement('div');
  p.className = 'gpop'; p.setAttribute('role', 'dialog');
  p.innerHTML = html;
  document.body.append(p);
  applyCss(p);
  const vw = innerWidth; const vh = innerHeight; const pw = p.offsetWidth; const ph = p.offsetHeight;
  let left = anchor.right + 8;
  if (left + pw > vw - 8) left = anchor.left - pw - 8;
  if (left < 8) left = Math.max(8, (vw - pw) / 2);
  const top = clamp(anchor.top, 8, Math.max(8, vh - ph - 8));
  p.style.left = `${left}px`; p.style.top = `${top}px`;

  const outside = (e) => {
    if (!p.contains(e.target) && !e.target.closest('.modal-backdrop, .snack')) close();
  };
  const close = () => {
    p.remove(); document.removeEventListener('pointerdown', outside, true);
    onClose?.(); if (popClose === close) popClose = null;
  };
  setTimeout(() => document.addEventListener('pointerdown', outside, true));
  p.querySelectorAll('[data-pclose]').forEach((b) => b.addEventListener('click', close));
  popClose = close;
  onMount?.(p, close);
  p.querySelector('input:not([type=hidden]), select, button:not([data-pclose])')?.focus({ preventScroll: true });
  return close;
}

/* ─────────── Detalle de una cita ─────────── */
function openDetail(e, rect) {
  if (!e) return;
  const s = minutesOf(e.start_at); const en = minutesOf(e.end_at);
  const me = S.session.user;
  const statusEditable = S.canStatus && (me.role !== 'medico' || e.doctor_id === me.id);
  popover(rect, `
    <div class="gpop__tools">
      ${S.manage && isOpen(e) ? '<button class="gbtn-icon" data-edit title="Editar cita" aria-label="Editar">✎</button>' : ''}
      ${S.manage && e.status !== 'atendida' ? '<button class="gbtn-icon" data-del title="Eliminar cita" aria-label="Eliminar">🗑</button>' : ''}
      <button class="gbtn-icon" data-pclose title="Cerrar" aria-label="Cerrar">✕</button>
    </div>
    <div class="gpop__row"><span class="sq" data-css="--c:${colorOf(e)}"></span>
      <div><div class="gpop__title ${e.status === 'cancelada' ? 'is-cancel' : ''}">${esc(e.service)}</div>
      <div class="gpop__sub">${longDate(parseD(e.start_at))} · ${fmtRange(s, en)}</div></div></div>
    <div class="gpop__row"><span class="ico">👤</span><div>${esc(e.patient_name)}<div class="gpop__sub">Doc. ${esc(e.patient_dni)}</div></div></div>
    <div class="gpop__row"><span class="ico">🩺</span><div>${esc(e.doctor_name)}</div></div>
    ${e.notes ? `<div class="gpop__row"><span class="ico">☰</span><div>${esc(e.notes)}</div></div>` : ''}
    <div class="gpop__row"><span class="ico">◉</span><div>${statusEditable
      ? `<select class="gsel gsel--sm" data-status aria-label="Estado">${Object.entries(STATUS_LABEL).map(([k, v]) =>
        `<option value="${k}" ${e.status === k ? 'selected' : ''}>${v}</option>`).join('')}</select>`
      : `<span class="${STATUS_BADGE[e.status]}">${STATUS_LABEL[e.status]}</span>`}</div></div>`, {
    onMount(p, close) {
      p.querySelector('[data-edit]')?.addEventListener('click', () => { close(); openFull(e); });
      p.querySelector('[data-del]')?.addEventListener('click', () => { close(); removeAppt(e); });
      p.querySelector('[data-status]')?.addEventListener('change', async (ev) => {
        try {
          await api.patch(`/appointments/${e.id}/status`, { status: ev.target.value });
          snackbar(`Estado: ${STATUS_LABEL[ev.target.value]}`);
          close(); load();
        } catch (err) { toast(err.message, 'bad'); }
      });
    },
  });
}

/** Lista de citas de un día ("N más" en la vista Mes). */
function openDayList(dateStr, rect) {
  const d = parseD(dateStr);
  const list = visible().filter((e) => e.start_at.slice(0, 10) === dateStr)
    .sort((a, b) => a.start_at.localeCompare(b.start_at));
  popover(rect, `
    <div class="gpop__tools"><button class="gbtn-icon" data-pclose aria-label="Cerrar">✕</button></div>
    <div class="daylist__h"><span>${DOW_SHORT[(d.getDay() + 6) % 7]}</span><b>${d.getDate()}</b></div>
    <div class="daylist">${list.map(chipHtml).join('')}</div>`, {
    onMount(p) {
      p.addEventListener('click', (ev) => {
        const c = ev.target.closest('.chip');
        if (c) openDetail(byId(c.dataset.id), c.getBoundingClientRect());
      });
    },
  });
}

/* ─────────── Crear rápido ─────────── */
const doctorOptions = (sel) => S.doctors.map((d) =>
  `<option value="${d.id}" ${d.id === Number(sel) ? 'selected' : ''}>${esc(d.full_name)}</option>`).join('');

function patientPicker(val = '') {
  return `<div class="pp">
    <input name="patient" list="rb-pats" placeholder="Paciente: nombre o DNI" value="${esc(val)}" autocomplete="off" />
    <datalist id="rb-pats">${S.patients.map((p) => `<option value="${esc(p.full_name)} · ${esc(p.dni)}"></option>`).join('')}</datalist>
    <button type="button" class="link-btn" data-newpat>+ Paciente nuevo</button>
    <div class="pp__new" hidden>
      <input name="new_dni" placeholder="DNI / CE" autocomplete="off" />
      <input name="new_name" placeholder="Nombre completo" autocomplete="off" />
      <input name="new_phone" placeholder="Teléfono (opcional)" autocomplete="off" />
    </div></div>`;
}

function wirePatientPicker(root) {
  const btn = root.querySelector('[data-newpat]');
  btn?.addEventListener('click', () => {
    const box = root.querySelector('.pp__new');
    box.hidden = !box.hidden;
    root.querySelector('[name=patient]').disabled = !box.hidden;
    box.querySelectorAll('input').forEach((i) => { i.disabled = box.hidden; });
    btn.textContent = box.hidden ? '+ Paciente nuevo' : 'Elegir paciente existente';
    (box.hidden ? root.querySelector('[name=patient]') : box.querySelector('input')).focus();
  });
  root.querySelectorAll('.pp__new input').forEach((i) => { i.disabled = true; });
}

/** Devuelve el id del paciente elegido o crea uno nuevo. */
async function resolvePatient(d) {
  if (d.new_dni || d.new_name) {
    const p = await api.post('/patients', { dni: d.new_dni, full_name: d.new_name, phone: d.new_phone });
    S.patients.push(p);
    return p.id;
  }
  const v = norm((d.patient || '').trim());
  const p = S.patients.find((x) => norm(`${x.full_name} · ${x.dni}`) === v || x.dni === v || norm(x.full_name) === v);
  if (!p) throw new Error('Elige un paciente de la lista o registra uno nuevo.');
  return p.id;
}

function checkTimes(d) {
  if (!d.date || !d.start || !d.end) throw new Error('Completa fecha y horas.');
  if (d.end <= d.start) throw new Error('La hora de fin debe ser posterior a la de inicio.');
}

function quickCreateDefault(rect) {
  const date = ymd(S.date);
  const s = date === todayLocal() ? clamp(Math.ceil(nowMinutes() / 30) * 30, 0, DAY_END - DEFAULT_MIN) : 9 * 60;
  openQuick({ date, s, e: s + DEFAULT_MIN }, rect || new DOMRect(innerWidth / 2 - 208, 90, 0, 0));
}

/* ─────────── Tratamientos → servicio y duración ─────────── */
const treatmentList = () => `<datalist id="rb-trat">${(S.treatments || []).map((t) =>
  `<option value="${esc(t.name)}">${t.duration_min} min · S/ ${t.price}</option>`).join('')}</datalist>`;

/** Al elegir un tratamiento conocido, la hora de fin se ajusta a su duración. */
function wireTreatmentDuration(form) {
  const svc = form.querySelector('[name=service]');
  const apply = () => {
    const t = (S.treatments || []).find((x) => x.name === svc.value.trim());
    if (!t || !form.start.value) return;
    const [h, m] = form.start.value.split(':').map(Number);
    const end = Math.min(h * 60 + m + t.duration_min, 23 * 60 + 45);
    form.end.value = `${String(Math.floor(end / 60)).padStart(2, '0')}:${String(end % 60).padStart(2, '0')}`;
  };
  svc.addEventListener('change', apply);
  form.start.addEventListener('change', apply);
}

function openQuick({ date, s, e }, rect, onClose) {
  popover(rect, `
    <div class="gpop__tools"><button class="gbtn-icon" data-pclose aria-label="Cerrar">✕</button></div>
    <form class="qc" novalidate>
      <input class="qc__title" name="service" list="rb-trat" placeholder="Agregar servicio" autocomplete="off" required />
      ${treatmentList()}
      <div class="gpop__row"><span class="ico">🕒</span>
        <div class="qc__when">
          <input type="date" name="date" value="${date}" required />
          <input type="time" name="start" step="900" value="${toHHMM(s)}" required />
          <span>–</span>
          <input type="time" name="end" step="900" value="${toHHMM(e)}" required />
        </div></div>
      <div class="gpop__row"><span class="ico">👤</span>${patientPicker()}</div>
      <div class="gpop__row"><span class="ico">🩺</span><select name="doctor_id">${doctorOptions(defaultDoctor())}</select></div>
      <div class="form-msg"></div>
      <div class="qc__foot">
        <button type="button" class="btn btn--ghost" data-more>Más opciones</button>
        <button type="submit" class="btn btn--primary">Guardar</button>
      </div>
    </form>`, {
    onClose,
    onMount(p, close) {
      const form = p.querySelector('form');
      wirePatientPicker(p);
      wireTreatmentDuration(form);
      p.querySelector('[data-more]').addEventListener('click', () => {
        const d = Object.fromEntries(new FormData(form));
        close();
        openFull(null, { service: d.service, date: d.date, start: d.start, end: d.end, doctor_id: d.doctor_id, patient: d.patient });
      });
      bindForm(form, async (d) => {
        if (!d.service?.trim()) throw new Error('Escribe el servicio (ej.: Consulta de rinoplastia).');
        checkTimes(d);
        const patient_id = await resolvePatient(d);
        await api.post('/appointments', {
          patient_id, doctor_id: d.doctor_id, service: d.service,
          start_at: `${d.date}T${d.start}`, end_at: `${d.date}T${d.end}`,
        });
        close();
        snackbar('Cita guardada');
        if (d.date !== ymd(S.date) && S.view === 'day') S.date = parseD(d.date);
        load();
      });
    },
  });
}

/* ─────────── Formulario completo (crear / editar) ─────────── */
function openFull(appt, pre = {}) {
  const edit = Boolean(appt);
  const v = edit
    ? { service: appt.service, date: appt.start_at.slice(0, 10), start: appt.start_at.slice(11), end: appt.end_at.slice(11),
      doctor_id: appt.doctor_id, notes: appt.notes || '', status: appt.status }
    : { service: '', date: ymd(S.date), start: '09:00', end: '09:30', doctor_id: defaultDoctor(), notes: '', patient: '', ...pre };
  modal({
    title: edit ? 'Editar cita' : 'Nueva cita',
    wide: true,
    body: `<form class="form-grid" novalidate>
      <label class="full">Servicio <input name="service" list="rb-trat" required value="${esc(v.service)}" placeholder="Ej.: Control post rinoplastia" autocomplete="off" />
        ${treatmentList()}</label>
      ${edit ? `<div class="full"><b>${esc(appt.patient_name)}</b> · Doc. ${esc(appt.patient_dni)}</div>`
        : `<label class="full">Paciente ${patientPicker(v.patient)}</label>`}
      <label>Médico <select name="doctor_id">${doctorOptions(v.doctor_id)}</select></label>
      <label>Fecha <input type="date" name="date" required value="${v.date}" /></label>
      <label>Inicio <input type="time" name="start" step="900" required value="${v.start}" /></label>
      <label>Fin <input type="time" name="end" step="900" required value="${v.end}" /></label>
      ${edit ? `<label>Estado <select name="status">${Object.entries(STATUS_LABEL).map(([k, l]) =>
        `<option value="${k}" ${v.status === k ? 'selected' : ''}>${l}</option>`).join('')}</select></label>` : ''}
      <label class="full">Notas <textarea name="notes">${esc(v.notes)}</textarea></label>
      <div class="form-msg full"></div>
      <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
        <button class="btn btn--primary" type="submit">Guardar</button></div>
    </form>`,
    onMount(root, close) {
      wirePatientPicker(root);
      wireTreatmentDuration(root.querySelector('form'));
      bindForm(root.querySelector('form'), async (d) => {
        checkTimes(d);
        const body = { service: d.service, doctor_id: d.doctor_id, notes: d.notes,
          start_at: `${d.date}T${d.start}`, end_at: `${d.date}T${d.end}` };
        if (edit) {
          await api.patch(`/appointments/${appt.id}`, body);
          if (d.status !== appt.status) await api.patch(`/appointments/${appt.id}/status`, { status: d.status });
        } else {
          await api.post('/appointments', { ...body, patient_id: await resolvePatient(d) });
        }
        close();
        snackbar(edit ? 'Cita actualizada' : 'Cita guardada');
        load();
      });
    },
  });
}

/* ─────────── Ir a una fecha (G) y ayuda (?) ─────────── */
function goToDate() {
  modal({
    title: 'Ir a la fecha',
    body: `<form class="grid" novalidate><input type="date" name="d" value="${ymd(S.date)}" required />
      <div class="modal__foot"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
      <button class="btn btn--primary" type="submit">Ir</button></div></form>`,
    onMount(root, close) {
      root.querySelector('form').addEventListener('submit', (e) => {
        e.preventDefault(); const v = e.target.d.value; if (v) { close(); goTo(v); }
      });
    },
  });
}

function showHelp() {
  const rows = [['D / W / M / A', 'Vista Día / Semana / Mes / Agenda'], ['T', 'Ir a hoy'],
    ['J o N', 'Periodo siguiente'], ['K o P', 'Periodo anterior'], ['C', 'Crear cita'],
    ['G', 'Ir a una fecha'], ['/', 'Buscar'], ['Esc', 'Cerrar ventana'], ['?', 'Ver esta ayuda']];
  modal({
    title: 'Atajos de teclado',
    body: `<div class="keys">${rows.map(([k, d]) => `<div><kbd>${k}</kbd></div><div>${d}</div>`).join('')}</div>
      <p class="small muted">También puedes arrastrar sobre un hueco para crear una cita, arrastrar una cita para moverla
      y estirar su borde inferior para cambiar la duración.</p>`,
  });
}
