/**
 * @file dni.js
 * @description Autocompletado por DNI para formularios de la intranet (pacientes y personal).
 *  - Al escribir 8 dígitos se consulta el proveedor y se rellena el nombre completo.
 *  - "🔎" fuerza la consulta; "🎲 DNI aleatorio" genera un DNI libre (proveedor de pruebas).
 * El proveedor real o de pruebas se elige en el servidor (patrón Adapter).
 */
import { api } from './api.js';
import { esc } from './ui.js';

/** Botones para colocar junto al campo DNI. */
export const dniButtons = (withRandom = true) => `
  <button type="button" class="btn btn--ghost btn--sm" data-dni-lookup title="Buscar el nombre con este DNI">🔎</button>
  ${withRandom ? '<button type="button" class="btn btn--ghost btn--sm" data-dni-random title="Asignar un DNI aleatorio libre">🎲 Aleatorio</button>' : ''}`;

/**
 * Conecta el autocompletado a un formulario.
 * @param {HTMLFormElement} form
 * @param {{ dni?: string, name?: string }} fields nombres de los campos
 */
/** Capacidades del proveedor (se consulta una vez): con el proveedor real no hay DNI aleatorio. */
let infoPromise;
const providerInfo = () => (infoPromise ??= api.get('/identity/info').catch(() => ({ random: true })));

export function wireDni(form, { dni = 'dni', name = 'full_name' } = {}) {
  const rnd = form.querySelector('[data-dni-random]');
  if (rnd) providerInfo().then((i) => { if (!i.random) rnd.hidden = true; });
  const dniInput = form.elements[dni];
  const nameInput = form.elements[name];
  const msg = form.querySelector('.form-msg');
  if (!dniInput || !nameInput) return;
  let last = '';
  let timer;

  const show = (text, ok = true) => {
    if (!msg) return;
    msg.className = `form-msg ${ok ? 'form-msg--ok' : ''}`;
    msg.innerHTML = text;
  };
  const fill = (r) => {
    dniInput.value = r.dni;
    nameInput.value = r.full_name;
    nameInput.classList.add('autofilled');
    setTimeout(() => nameInput.classList.remove('autofilled'), 1600);
    show(`✓ ${r.random ? 'DNI aleatorio asignado' : 'Nombre completado'} · <span class="small">${esc(r.source)}</span>`);
  };
  const lookup = async (force = false) => {
    const v = dniInput.value.trim();
    if (!/^\d{8}$/.test(v) || (v === last && !force)) return;
    last = v;
    show('Buscando datos del DNI…');
    try { fill(await api.get(`/identity/dni/${v}`)); } catch (e) { show(esc(e.message), false); }
  };

  dniInput.setAttribute('inputmode', 'numeric');
  dniInput.addEventListener('input', () => {
    dniInput.value = dniInput.value.replace(/\s/g, '');
    clearTimeout(timer);
    timer = setTimeout(() => lookup(), 350);              // al completar 8 dígitos se rellena solo
  });
  form.querySelector('[data-dni-lookup]')?.addEventListener('click', () => lookup(true));
  form.querySelector('[data-dni-random]')?.addEventListener('click', async (e) => {
    e.target.disabled = true;
    try { const r = await api.get('/identity/dni-aleatorio'); last = r.dni; fill(r); } catch (err) { show(esc(err.message), false); }
    finally { e.target.disabled = false; }
  });
}
