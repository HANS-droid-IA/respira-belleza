/**
 * @file js/sitio/inicio.js
 * @description Página de inicio: cifras, tratamientos destacados, productos y equipo,
 * todo leído de PostgreSQL (AHOMcuenta) a través de /api/public.
 */
import { api, esc, $, $$, initials, teamPhoto, clinicInfo, reveal } from './comun.js';
import { treatmentCard, productCard } from './tarjetas.js';
import { guideCard, wireGuides } from './visor.js';

async function stats() {
  try {
    const { stats: s } = await clinicInfo();
    document.querySelectorAll('[data-stat]').forEach((el) => countUp(el, Number(s[el.dataset.stat] || 0)));
  } catch { /* opcional */ }
}

/** Animación de conteo (respeta "reducir movimiento"). */
function countUp(el, target) {
  el.textContent = target;                                   // valor final siempre visible
  if (document.hidden || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const t0 = performance.now();
  const tick = (t) => {
    const k = Math.min(1, (t - t0) / 1200);
    el.textContent = Math.round(target * (1 - (1 - k) ** 3));
    if (k < 1) requestAnimationFrame(tick);
  };
  requestAnimationFrame(tick);
}

async function featured() {
  const list = await api('GET', '/public/treatments');
  const top = list.filter((t) => t.featured).slice(0, 6);
  $('#featured').innerHTML = (top.length ? top : list.slice(0, 6)).map(treatmentCard).join('');
}

async function products() {
  const list = await api('GET', '/public/products');
  const pick = list.filter((p) => p.available && p.category === 'Dermocosmética').slice(0, 4);
  const rest = list.filter((p) => p.available && !pick.includes(p));
  $('#products').innerHTML = [...pick, ...rest].slice(0, 8).map(productCard).join('') || '<div class="empty">Pronto tendremos productos disponibles.</div>';
}

async function team() {
  const docs = await api('GET', '/public/team');
  $('#team').innerHTML = docs.map((d) => `<article class="card doc reveal">
    <div class="avatar avatar--photo">${esc(initials(d.full_name))}<img src="${esc(teamPhoto(d.full_name))}" alt="Foto de ${esc(d.full_name)}" width="320" height="320" loading="lazy" /></div>
    <h3>${esc(d.full_name)}</h3><p>${esc(d.specialty)}</p></article>`).join('');
  // Sin foto disponible: se quita la imagen y quedan las iniciales.
  $$('#team .avatar img').forEach((img) => {
    if (img.complete && img.naturalWidth === 0) img.remove();
    else img.addEventListener('error', () => img.remove(), { once: true });
  });
}

async function contact() {
  try {
    const i = await clinicInfo();
    const cards = [['📍', 'Dirección', esc(i.address)], ['🕘', 'Horario', esc(i.hours)]];
    if (i.phone) cards.push(['📞', 'Teléfono', `<a href="tel:${esc(i.phone.replace(/\s/g, ''))}">${esc(i.phone)}</a>`]);
    if (i.email) cards.push(['✉️', 'Correo', `<a href="mailto:${esc(i.email)}">${esc(i.email)}</a>`]);
    cards.push(['📅', 'Citas en línea', '<a href="/mi-cuenta#reservar">Reservar ahora</a>']);
    $('#contact-cards').innerHTML = cards.map(([ico, t, v]) =>
      `<div class="card reveal"><span class="ico" aria-hidden="true">${ico}</span><div><b>${t}</b>${v}</div></div>`).join('');
  } catch { /* opcional */ }
}

async function guides() {
  const { items } = await api('GET', '/public/documents');
  const list = items.filter((d) => d.file_kind === 'ppt').slice(0, 3);
  $('#guides').innerHTML = list.map(guideCard).join('') || '<div class="empty">Pronto publicaremos guías para pacientes.</div>';
  wireGuides($('#guides'), items);
}

await Promise.allSettled([stats(), featured(), products(), guides(), team(), contact()]);
reveal();
