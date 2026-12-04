/**
 * @file views/treatments.js
 * @description Tratamientos / servicios (fusión EstéticaPlus). La agenda usa esta
 * lista para proponer el servicio y su duración.
 */
import { api } from '../api.js';
import { esc, table, modal, bindForm, toast, money } from '../ui.js';

const AREA = { estetica: 'Estética', cirugia: 'Cirugía nasal', orl: 'Otorrinolaringología' };
const AREA_BADGE = { estetica: 'badge badge--blush', cirugia: 'badge', orl: 'badge badge--ok' };

export async function render(el, session, area = '') {
  const manage = session.can('treatments:manage');
  const all = await api.get('/treatments', manage ? { all: '1' } : undefined);
  const rows = area ? all.filter((t) => t.area === area) : all;

  el.innerHTML = `
    <div class="card">
      <div class="toolbar">
        <div class="tabs" id="t-tabs">
          <button class="${!area ? 'active' : ''}" data-area="">Todos (${all.length})</button>
          ${Object.entries(AREA).map(([k, v]) => `<button class="${area === k ? 'active' : ''}" data-area="${k}">${v}</button>`).join('')}
        </div>
        <div class="spacer"></div>
        ${manage ? '<button class="btn btn--primary" id="t-new">+ Tratamiento</button>' : ''}
      </div>
    </div>
    <div class="card">
      ${table(rows, [
        { label: 'Tratamiento', render: (t) => `<b>${esc(t.name)}</b><div class="small muted">${esc(t.description || '')}</div>` },
        { label: 'Área', render: (t) => `<span class="${AREA_BADGE[t.area]}">${AREA[t.area]}</span>` },
        { label: 'Duración', cls: 'num', render: (t) => `${t.duration_min} min` },
        { label: 'Precio', cls: 'num', render: (t) => money(t.price) },
        { label: 'Indicaciones previas', render: (t) => `<span class="small">${esc(t.requirements || '—')}</span>` },
        ...(manage ? [
          { label: 'Estado', render: (t) => t.active ? '<span class="badge badge--ok">Activo</span>' : '<span class="badge badge--muted">Inactivo</span>' },
          { label: '', cls: 'actions', render: (t) => `<button class="btn btn--ghost btn--sm" data-edit="${t.id}">Editar</button>` },
        ] : []),
      ], 'Sin tratamientos')}
    </div>`;

  const refresh = () => render(el, session, area);
  el.querySelectorAll('[data-area]').forEach((b) => b.addEventListener('click', () => render(el, session, b.dataset.area)));
  el.querySelector('#t-new')?.addEventListener('click', () => form(null, refresh));
  el.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () =>
    form(all.find((t) => t.id === Number(b.dataset.edit)), refresh)));
}

function form(t, onSaved) {
  modal({
    title: t ? 'Editar tratamiento' : 'Nuevo tratamiento',
    body: `<form class="form-grid" novalidate>
      <label class="full">Nombre <input name="name" required maxlength="120" value="${esc(t?.name || '')}" /></label>
      <label>Área <select name="area">${Object.entries(AREA).map(([k, v]) =>
        `<option value="${k}" ${t?.area === k ? 'selected' : ''}>${v}</option>`).join('')}</select></label>
      <label>Duración (min) <input type="number" name="duration_min" min="10" max="480" step="5" required value="${t?.duration_min ?? 30}" /></label>
      <label>Precio (S/) <input type="number" name="price" min="0.01" step="0.01" required value="${t?.price ?? ''}" /></label>
      ${t ? `<label>Estado <select name="active"><option value="true" ${t.active ? 'selected' : ''}>Activo</option>
        <option value="false" ${!t.active ? 'selected' : ''}>Inactivo</option></select></label>` : ''}
      <label class="full">Descripción <input name="description" maxlength="500" value="${esc(t?.description || '')}" /></label>
      <label class="full">Indicaciones previas <textarea name="requirements" maxlength="1000" rows="2">${esc(t?.requirements || '')}</textarea></label>
      <div class="form-msg full"></div>
      <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
      <button class="btn btn--primary" type="submit">Guardar</button></div></form>`,
    onMount(root, close) {
      bindForm(root.querySelector('form'), async (d) => {
        if (t) await api.patch(`/treatments/${t.id}`, d); else await api.post('/treatments', d);
        close(); toast('Tratamiento guardado', 'ok'); onSaved();
      });
    },
  });
}
