/**
 * @file js/sitio/comun.js
 * @description Utilidades compartidas por la página web pública: cabecera, menú móvil,
 * animaciones al hacer scroll, datos de contacto y acceso a la API.
 * Todo el contenido dinámico pasa por `esc()` (sin HTML inyectado) y no hay
 * estilos ni scripts en línea (la CSP los bloquea).
 */

/** Escapa texto para insertarlo en HTML. */
export const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
export const money = (n) => `S/ ${Number(n || 0).toLocaleString('es-PE', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
export const $ = (s, r = document) => r.querySelector(s);
export const $$ = (s, r = document) => [...r.querySelectorAll(s)];

export const AREA = { cirugia: 'Cirugía nasal', orl: 'Otorrinolaringología', estetica: 'Medicina estética' };
export const AREA_IMG = { cirugia: '/img/web/area-cirugia.jpg', orl: '/img/web/area-orl.jpg', estetica: '/img/web/area-estetica.jpg' };

/**
 * Fotos reales (Pixabay / Pexels, uso libre) con respaldo: si una foto .jpg aún no se descargó
 * (DESCARGAR-IMAGENES.bat), se muestra la ilustración .svg del mismo nombre.
 */
const toSvg = (src) => src.replace(/\.jpg(\?.*)?$/, '.svg');
const useFallback = (img) => {
  if (!img.src || !/\/img\/web\/(?!equipo\/).*\.jpg/.test(img.src) || img.dataset.fellBack) return;
  img.dataset.fellBack = '1';
  img.src = toSvg(img.getAttribute('src'));
};
document.addEventListener('error', (e) => { if (e.target instanceof HTMLImageElement) useFallback(e.target); }, true);
const checkBroken = () => document.querySelectorAll('img').forEach((i) => { if (i.complete && i.naturalWidth === 0) useFallback(i); });
if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', checkBroken); else checkBroken();

/** Foto del producto según su categoría (con respaldo a la ilustración). */
export function productImg(category = '') {
  const c = category.toLowerCase();
  if (c.includes('dermo')) return '/img/web/prod-crema.jpg';
  if (c.includes('medic')) return '/img/web/prod-pastilla.jpg';
  if (c.includes('cura')) return '/img/web/prod-venda.jpg';
  if (c.includes('limpieza') || c.includes('bioseg')) return '/img/web/prod-spray.jpg';
  return '/img/web/prod-gota.jpg';
}

/**
 * Foto del especialista: /img/web/equipo/<dr|dra>-<nombre>-<apellido>.jpg
 * (p. ej. "Dra. Ana Vega" -> dra-ana-vega.jpg). Si no existe, se ven las iniciales.
 */
export const teamPhoto = (name = '') => `/img/web/equipo/${name.normalize('NFD').replace(/[̀-ͯ]/g, '')
  .toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '')}.jpg`;

/** Iniciales para el avatar. */
export const initials = (name = '') => name.replace(/^(Dra?\.)\s*/i, '').split(/\s+/).slice(0, 2).map((w) => w[0] || '').join('').toUpperCase();

/* ─────────────── API ─────────────── */
const TOKEN_KEY = 'rb_portal_token';
export const portalToken = {
  get: () => sessionStorage.getItem(TOKEN_KEY),
  set: (t) => (t ? sessionStorage.setItem(TOKEN_KEY, t) : sessionStorage.removeItem(TOKEN_KEY)),
};

export class ApiError extends Error {
  constructor(status, data) {
    super(data?.error?.message || 'Ocurrió un error. Inténtalo nuevamente.');
    this.status = status;
    this.code = data?.error?.code;
    this.field = data?.error?.field;          // campo duplicado o inválido (para resaltarlo)
    this.data = data?.error || {};            // datos extra (p. ej. a qué correo se envió el código)
  }
}

/** Petición JSON a /api. Con `auth` envía el token del paciente. */
export async function api(method, url, body, auth = false) {
  const headers = {};
  if (body) headers['Content-Type'] = 'application/json';
  if (auth && portalToken.get()) headers.Authorization = `Bearer ${portalToken.get()}`;
  let res;
  try {
    res = await fetch(`/api${url}`, { method, headers, body: body ? JSON.stringify(body) : undefined });
  } catch {
    throw new ApiError(0, { error: { message: 'No hay conexión con la clínica. Revisa tu internet.' } });
  }
  if (res.status === 204) return null;
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(res.status, data);
  return data;
}

export function toast(msg, type = '') {
  const t = document.createElement('div');
  t.className = `toast ${type ? `toast--${type}` : ''}`;
  t.textContent = msg;
  $('#toasts')?.append(t);
  setTimeout(() => t.remove(), 4500);
}

/* ─────────────── Cabecera, menú y animaciones ─────────────── */
function setupHeader() {
  const header = $('#site-header');
  const onScroll = () => header.classList.toggle('is-scrolled', window.scrollY > 8);
  onScroll();
  window.addEventListener('scroll', onScroll, { passive: true });
  const btn = $('#menu-btn');
  btn?.addEventListener('click', () => {
    const open = header.classList.toggle('is-open');
    btn.setAttribute('aria-expanded', String(open));
    btn.textContent = open ? '✕' : '☰';
  });
  $$('.site-nav a').forEach((a) => a.addEventListener('click', () => header.classList.remove('is-open')));
  if (portalToken.get()) $$('[data-account-link]').forEach((a) => { a.textContent = 'Mis citas'; });
}

/** Revela elementos `.reveal` cuando entran en pantalla. */
export function reveal(root = document) {
  const items = $$('.reveal:not(.is-visible)', root);
  if (!('IntersectionObserver' in window)) { items.forEach((i) => i.classList.add('is-visible')); return; }
  const io = new IntersectionObserver((entries) => entries.forEach((e) => {
    if (e.isIntersecting) { e.target.classList.add('is-visible'); io.unobserve(e.target); }
  }), { threshold: 0.12 });
  items.forEach((i) => io.observe(i));
}

/** Datos de la clínica (contacto, horario, cifras) desde /api/public/info. */
let infoPromise;
export const clinicInfo = () => (infoPromise ??= api('GET', '/public/info'));

async function fillContact() {
  $$('[data-year]').forEach((e) => { e.textContent = new Date().getFullYear(); });
  try {
    const info = await clinicInfo();
    $$('[data-info]').forEach((e) => { if (info[e.dataset.info]) e.textContent = info[e.dataset.info]; });
    const list = $('[data-contact-list]');
    if (list) {
      if (info.phone) list.insertAdjacentHTML('beforeend', `<li><a href="tel:${esc(info.phone.replace(/\s/g, ''))}">${esc(info.phone)}</a></li>`);
      if (info.email) list.insertAdjacentHTML('beforeend', `<li><a href="mailto:${esc(info.email)}">${esc(info.email)}</a></li>`);
    }
  } catch { /* la página funciona aunque falle este bloque */ }
}

setupHeader();
fillContact();
reveal();
