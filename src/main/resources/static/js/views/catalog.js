/**
 * @file views/catalog.js
 * @description Catálogo jerárquico (patrón Composite en el servidor):
 * familia › categoría › producto, con totales calculados recursivamente.
 */
import { api } from '../api.js';
import { esc, money } from '../ui.js';

export async function render(el) {
  const root = await api.get('/catalog');
  el.innerHTML = `
    <div class="grid grid--stats">
      <div class="card stat"><div class="stat__label">Productos activos</div><div class="stat__value">${root.products}</div></div>
      <div class="card stat"><div class="stat__label">Familias</div><div class="stat__value">${root.children.length}</div></div>
      <div class="card stat"><div class="stat__label">Valor del almacén</div><div class="stat__value stat__value--sm">${money(root.value)}</div></div>
    </div>
    <div class="card">
      <div class="card__head"><h3>${esc(root.name)}</h3>
        <input id="c-q" placeholder="Filtrar productos…" autocomplete="off" /></div>
      <div class="tree" id="c-tree">${root.children.map((n) => node(n)).join('')}</div>
    </div>`;

  const q = el.querySelector('#c-q');
  q.addEventListener('input', () => {
    const term = q.value.trim().toLowerCase();
    el.querySelectorAll('.tree__leaf').forEach((li) => { li.hidden = term && !li.dataset.name.includes(term); });
    el.querySelectorAll('.tree details').forEach((d) => {
      const visible = d.querySelectorAll('.tree__leaf:not([hidden])').length;
      d.hidden = term && !visible;
      d.open = !!term && visible > 0;
    });
  });
}

/** Pinta un nodo: los compuestos como <details>, las hojas como filas. */
function node(n) {
  if (n.type === 'PRODUCTO') {
    return `<div class="tree__leaf" data-name="${esc(`${n.name} ${n.sku}`.toLowerCase())}">
      <code>${esc(n.sku)}</code><span class="tree__name">${esc(n.name)}</span>
      ${n.sellable ? `<span class="badge badge--blush">Venta ${money(n.sale_price)}</span>` : ''}
      <span class="small muted num">${n.stock} ${esc(n.unit)}</span></div>`;
  }
  return `<details class="tree__node tree__node--${n.type.toLowerCase()}">
    <summary><b>${esc(n.name)}</b>
      <span class="small muted">${n.products} productos · stock ${Math.round(n.stock)} · ${money(n.value)}</span></summary>
    <div class="tree__children">${n.children.map((c) => node(c)).join('')}</div></details>`;
}
