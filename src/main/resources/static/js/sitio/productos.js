/**
 * @file js/sitio/productos.js
 * @description Catálogo público de productos (precio y disponibilidad; nunca costo ni stock exacto).
 */
import { api, esc, $, $$, reveal } from './comun.js';
import { productCard } from './tarjetas.js';

const [all, cats] = await Promise.all([api('GET', '/public/products'), api('GET', '/public/product-categories')]);
let cat = '';
const norm = (s) => (s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();

$('#q').insertAdjacentHTML('beforebegin', cats.map((c) => `<button data-cat="${esc(c)}">${esc(c)}</button>`).join(''));

function paint() {
  const q = norm($('#q').value);
  const rows = all.filter((p) => (!cat || p.category === cat) && (!q || norm(p.name).includes(q)));
  $('#count').textContent = `${rows.length} producto(s) · precios incluyen IGV · compra en la clínica`;
  $('#list').innerHTML = rows.map(productCard).join('') || '<div class="empty">No encontramos productos con ese criterio.</div>';
  $$('#cats [data-cat]').forEach((b) => b.classList.toggle('is-active', b.dataset.cat === cat));
  reveal();
}

$('#cats').addEventListener('click', (e) => {
  const b = e.target.closest('[data-cat]');
  if (b) { cat = b.dataset.cat; paint(); }
});
$('#q').addEventListener('input', paint);
paint();
