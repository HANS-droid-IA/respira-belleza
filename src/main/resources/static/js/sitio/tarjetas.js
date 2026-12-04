/**
 * @file js/sitio/tarjetas.js
 * @description Plantillas de tarjetas (tratamiento y producto) reutilizadas en varias páginas.
 */
import { esc, money, AREA, AREA_IMG, productImg } from './comun.js';

/** Tarjeta de tratamiento (compartida con la página de tratamientos). */
export function treatmentCard(t) {
  return `<article class="card tcard reveal">
    <div class="tcard__top"><img src="${AREA_IMG[t.area]}" alt="" width="64" height="48" />
      <div><span class="chip ${t.area === 'estetica' ? 'chip--gold' : ''}">${esc(AREA[t.area])}</span><h3>${esc(t.name)}</h3></div></div>
    <p>${esc(t.description || '')}</p>
    ${t.requirements ? `<p class="req">📋 ${esc(t.requirements)}</p>` : ''}
    <div class="tcard__foot">
      <div class="price"><small>${t.duration_min} min · desde</small>${money(t.price)}</div>
      <a class="btn btn--brand btn--sm" href="/mi-cuenta?t=${t.id}#reservar">Reservar</a>
    </div></article>`;
}

/** Tarjeta de producto (compartida con la página de productos). */
export function productCard(p) {
  const stock = !p.available ? '<span class="chip chip--bad">Agotado</span>'
    : p.few_left ? '<span class="chip chip--warn">Últimas unidades</span>' : '<span class="chip chip--ok">Disponible</span>';
  return `<article class="card pcard reveal">
    <img src="${productImg(p.category)}" alt="" width="240" height="192" loading="lazy" />
    <span class="small muted">${esc(p.category)}</span>
    <h3>${esc(p.name)}</h3>
    <div class="pcard__row"><b class="price">${money(p.sale_price)}</b>${stock}</div></article>`;
}
