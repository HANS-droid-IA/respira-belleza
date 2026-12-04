/**
 * @file js/sitio/tratamientos.js
 * @description Catálogo público de tratamientos con filtro por área y búsqueda.
 * El área se puede preseleccionar con el ancla: /tratamientos#orl
 */
import { api, $, $$, reveal, clinicInfo } from './comun.js';
import { treatmentCard } from './tarjetas.js';

const all = await api('GET', '/public/treatments');
let area = ['cirugia', 'orl', 'estetica'].includes(location.hash.slice(1)) ? location.hash.slice(1) : '';
const norm = (s) => (s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();

function paint() {
  const q = norm($('#q').value);
  const rows = all.filter((t) => (!area || t.area === area) && (!q || norm(`${t.name} ${t.description}`).includes(q)));
  $('#list').innerHTML = rows.map(treatmentCard).join('') || '<div class="empty">No encontramos tratamientos con ese criterio.</div>';
  $$('#filters [data-area]').forEach((b) => b.classList.toggle('is-active', b.dataset.area === area));
  reveal();
}

$$('#filters [data-area]').forEach((b) => b.addEventListener('click', () => {
  area = b.dataset.area;
  history.replaceState(null, '', area ? `#${area}` : location.pathname);
  paint();
}));
$('#q').addEventListener('input', paint);
paint();
clinicInfo().then((i) => { $('#policy').textContent = `Reservas en línea: ${i.policy}.`; }).catch(() => {});
