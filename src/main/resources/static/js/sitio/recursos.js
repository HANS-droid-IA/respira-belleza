/**
 * @file js/sitio/recursos.js
 * @description Página pública «Guías y presentaciones» (documentos publicados por la clínica).
 */
import { api, esc, $, $$, reveal } from './comun.js';
import { guideCard, wireGuides } from './visor.js';

const { items, categories } = await api('GET', '/public/documents');
let cat = '';
const norm = (s) => (s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
$('#q').insertAdjacentHTML('beforebegin', categories.map((c) => `<button data-cat="${esc(c)}">${esc(c)}</button>`).join(''));

function paint() {
  const q = norm($('#q').value);
  const rows = items.filter((d) => (!cat || d.category === cat) && (!q || norm(`${d.title} ${d.description} ${d.outline}`).includes(q)));
  $('#list').innerHTML = rows.map(guideCard).join('') || '<div class="empty">No encontramos guías con ese criterio.</div>';
  $$('#cats [data-cat]').forEach((b) => b.classList.toggle('is-active', b.dataset.cat === cat));
  wireGuides($('#list'), items);
  reveal();
}
$('#cats').addEventListener('click', (e) => { const b = e.target.closest('[data-cat]'); if (b) { cat = b.dataset.cat; paint(); } });
$('#q').addEventListener('input', paint);
paint();
