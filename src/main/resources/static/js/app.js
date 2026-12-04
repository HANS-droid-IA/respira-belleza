/**
 * @file js/app.js
 * @description Punto de entrada del frontend (SPA).
 *
 * Patrones:
 *   - **Front Controller / Router por hash**: cada ruta (#/citas, #/inventario)
 *     se resuelve a un módulo de vista.
 *   - **Session store**: el perfil del usuario y sus permisos viven en `session`;
 *     el menú se construye a partir de los permisos (el servidor vuelve a
 *     validar todo, la UI solo oculta lo que no corresponde).
 */
import { api } from './api.js';
import { $, esc, toast } from './ui.js';
import { setupLogin, setupReset, openChangePassword } from './auth.js';
import * as Dashboard from './views/dashboard.js';
import * as Attendance from './views/attendance.js';
import * as Overtime from './views/overtime.js';
import * as Patients from './views/patients.js';
import * as Appointments from './views/appointments.js';
import * as Inventory from './views/inventory.js';
import * as Users from './views/users.js';
import * as Recovery from './views/recovery.js';
import * as Audit from './views/audit.js';
import * as Sales from './views/sales.js';
import * as Treatments from './views/treatments.js';
import * as Reports from './views/reports.js';
import * as Catalog from './views/catalog.js';
import * as Documents from './views/documents.js';
import * as Notifications from './views/notifications.js';

/** Estado de sesión compartido con las vistas. */
export const session = {
  user: null,
  can(perm) { return this.user?.permissions.includes(perm); },
};

/** Tabla de rutas: path → vista + permiso requerido (texto o lista: basta uno). */
const ROUTES = [
  { path: '/',             label: 'Inicio',             icon: '🏠', view: Dashboard },
  { path: '/asistencia',   label: 'Mi asistencia',      icon: '⏱️', view: Attendance,   perm: 'attendance:self' },
  { path: '/horas-extra',  label: 'Horas extra',        icon: '📊', view: Overtime,     perm: 'attendance:report' },
  { path: '/pacientes',    label: 'Pacientes e historiales', icon: '🩺', view: Patients, perm: 'patients:view' },
  { path: '/citas',        label: 'Citas',              icon: '📅', view: Appointments, perm: 'appointments:view' },
  { path: '/inventario',   label: 'Inventario',         icon: '📦', view: Inventory,    perm: 'inventory:view' },
  { path: '/catalogo',     label: 'Catálogo',           icon: '🗂️', view: Catalog,      perm: 'inventory:view' },
  /* ── Módulo comercial (fusión EstéticaPlus) ── */
  { path: '/punto-venta',  label: 'Punto de venta',     icon: '🛒', view: { render: Sales.renderPos },     perm: 'sales:create' },
  { path: '/ventas',       label: 'Ventas',             icon: '🧾', view: { render: Sales.renderHistory }, perm: ['sales:create', 'sales:manage'] },
  { path: '/tratamientos', label: 'Tratamientos',       icon: '💆', view: Treatments,   perm: 'treatments:view' },
  { path: '/reportes',     label: 'Reportes',           icon: '📈', view: Reports,      perm: 'reports:view' },
  { path: '/documentos',   label: 'Documentos y PPT',   icon: '📊', view: Documents,    perm: 'docs:view' },
  { path: '/notificaciones', label: 'Notificaciones',   icon: '🔔', view: Notifications, perm: 'audit:view' },
  { path: '/usuarios',     label: 'Usuarios',           icon: '👥', view: Users,        perm: 'users:manage' },
  { path: '/recuperaciones', label: 'Recuperaciones',   icon: '🔑', view: Recovery,     perm: 'recovery:approve' },
  { path: '/auditoria',    label: 'Auditoría',          icon: '🛡️', view: Audit,        perm: 'audit:view' },
];

const allowedRoutes = () => ROUTES.filter((r) => !r.perm || [].concat(r.perm).some((p) => session.can(p)));

/* ─────────────── Pantallas ─────────────── */
function showAuth(mode = 'login', token) {
  $('#app-shell').hidden = true;
  $('#auth-screen').hidden = false;
  $('#login-form').hidden = mode !== 'login';
  $('#reset-form').hidden = mode !== 'reset';
  if (mode === 'reset') setupReset(token, () => { location.hash = '#/'; });
  else $('#login-form').username.focus();
}

function showApp() {
  $('#auth-screen').hidden = true;
  $('#app-shell').hidden = false;
  const u = session.user;
  $('#user-card').innerHTML = `<b>${esc(u.full_name)}</b>${esc(u.role_label)} · @${esc(u.username)}`;
  renderNav();
  if (u.must_change_password) {
    openChangePassword({ forced: true, onDone: refreshProfile });
  }
  route();
}

function renderNav() {
  const current = currentPath();
  $('#nav').innerHTML = allowedRoutes().map((r) =>
    `<a href="#${r.path}" class="${r.path === current ? 'active' : ''}"><span>${r.icon}</span>${esc(r.label)}</a>`).join('');
}

const currentPath = () => (location.hash.slice(1).split('?')[0] || '/');

/** Resuelve la ruta actual y pinta la vista. */
async function route() {
  const hash = location.hash.slice(1);
  if (hash.startsWith('/restablecer')) {
    const token = new URLSearchParams(hash.split('?')[1]).get('token');
    if (session.user) logout(false);
    return showAuth('reset', token);
  }
  if (!session.user) return showAuth('login');

  const r = allowedRoutes().find((x) => x.path === currentPath()) || ROUTES[0];
  $('#view-title').textContent = r.label;
  renderNav();
  $('#sidebar').classList.remove('open');
  const el = $('#view');
  el.className = 'view'; // cada vista decide su layout (p. ej. la agenda usa 'view--flush')
  el.innerHTML = '<div class="muted">Cargando…</div>';
  try {
    await r.view.render(el, session);
  } catch (err) {
    if (err.code === 'MUST_CHANGE_PASSWORD') el.innerHTML = '<div class="alert">Cambia tu contraseña temporal para continuar.</div>';
    else el.innerHTML = `<div class="alert alert--bad">${esc(err.message)}</div>`;
  }
  el.focus({ preventScroll: true });
}

async function refreshProfile() {
  session.user = await api.get('/auth/me');
  showApp();
}

function logout(navigate = true) {
  api.token = null;
  session.user = null;
  $('#modal-root').innerHTML = '';
  if (navigate) { location.hash = '#/'; showAuth('login'); }
}

/* ─────────────── Arranque ─────────────── */
async function boot() {
  api.onUnauthorized((err) => { logout(); toast(err.message, 'bad'); });

  setupLogin((user) => { session.user = user; location.hash = '#/'; showApp(); });

  // Acciones globales (delegación de eventos: sin JS inline por la CSP)
  document.addEventListener('click', (e) => {
    const a = e.target.closest('[data-action]');
    if (!a) return;
    if (a.dataset.action === 'logout') logout();
    if (a.dataset.action === 'change-password') openChangePassword({ onDone: refreshProfile });
    if (a.dataset.action === 'toggle-menu') $('#sidebar').classList.toggle('open');
  });
  window.addEventListener('hashchange', route);

  if (api.token && !location.hash.startsWith('#/restablecer')) {
    try { session.user = await api.get('/auth/me'); return showApp(); } catch { api.token = null; }
  }
  route();
}

boot();
