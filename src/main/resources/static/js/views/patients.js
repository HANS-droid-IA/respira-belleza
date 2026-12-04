/**
 * @file views/patients.js
 * @description Pacientes e historiales médicos. Alta con autocompletado por DNI (o DNI aleatorio),
 * aviso de perfiles duplicados y adjuntos visibles: presentaciones PPT/PPTX, PDF, imágenes, Word y Excel.
 */
import { api } from '../api.js';
import { esc, table, modal, bindForm, toast, fmtDate, fmtDateTime } from '../ui.js';
import { dniButtons, wireDni } from '../dni.js';
import { KIND, kindOfMime, coverHtml, loadThumbs, openFile, openSlides } from '../files.js';
import { openRinoForm, viewRino, downloadRinoTemplate } from './rino.js';

/** ¿El usuario puede autocompletar por DNI? (lo fija render para el formulario). */
let canLookup = false;

export async function render(el, session, q = '') {
  canLookup = session.can('identity:lookup');
  const rows = await api.get('/patients', { q });
  el.innerHTML = `
    <div class="card">
      <div class="toolbar">
        <form id="p-search" class="row"><input name="q" placeholder="Buscar por nombre o documento" value="${esc(q)}" />
          <button class="btn btn--ghost">Buscar</button></form>
        <div class="spacer"></div>
        ${session.can('patients:manage') ? '<button class="btn btn--primary" id="p-new">+ Nuevo paciente</button>' : ''}
      </div>
    </div>
    <div class="card">
      ${table(rows, [
        { label: 'Paciente', render: (r) => `<b>${esc(r.full_name)}</b>` },
        { label: 'Documento', render: (r) => esc(r.dni) },
        { label: 'Teléfono', render: (r) => esc(r.phone || '—') },
        { label: 'Alergias', render: (r) => r.allergies ? `<span class="badge badge--bad">${esc(r.allergies)}</span>` : '—' },
        { label: 'Historiales', cls: 'num', render: (r) => r.records },
        { label: '', cls: 'actions', render: (r) => `<button class="btn btn--ghost btn--sm" data-open="${r.id}">Abrir</button>` },
      ], 'No se encontraron pacientes')}
    </div>`;

  el.querySelector('#p-search').addEventListener('submit', (e) => { e.preventDefault(); render(el, session, e.target.q.value); });
  el.querySelector('#p-new')?.addEventListener('click', () => patientForm(null, () => render(el, session, q)));
  el.querySelectorAll('[data-open]').forEach((b) =>
    b.addEventListener('click', () => openPatient(Number(b.dataset.open), session, () => render(el, session, q))));
}

/** Formulario de alta/edición de paciente. */
function patientForm(p, onSaved) {
  modal({
    title: p ? 'Editar paciente' : 'Nuevo paciente',
    body: `<form class="form-grid" novalidate>
      <label>Documento (DNI/CE) <span class="row nowrap"><input name="dni" required maxlength="15" value="${esc(p?.dni || '')}" ${p ? 'disabled' : ''}
          placeholder="8 dígitos: se completa el nombre" />
        ${!p && canLookup ? dniButtons(true) : ''}</span></label>
      <label>Nombre completo <input name="full_name" required value="${esc(p?.full_name || '')}" /></label>
      <label>Fecha de nacimiento <input type="date" name="birth_date" value="${esc(p?.birth_date || '')}" /></label>
      <label>Teléfono <input name="phone" value="${esc(p?.phone || '')}" /></label>
      <label class="full">Correo <input type="email" name="email" value="${esc(p?.email || '')}" /></label>
      <label class="full">Alergias / alertas médicas <input name="allergies" value="${esc(p?.allergies || '')}" /></label>
      <div class="form-msg full"></div>
      <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
      <button class="btn btn--primary" type="submit">Guardar</button></div></form>`,
    onMount(root, close) {
      // Autocompletado por DNI (patrón Adapter en el servidor: proveedor de pruebas o real)
      if (!p && canLookup) wireDni(root.querySelector('form'));
      bindForm(root.querySelector('form'), async (d) => {
        if (p) await api.patch(`/patients/${p.id}`, d); else await api.post('/patients', d);
        close(); toast('Paciente guardado', 'ok'); onSaved();
      });
    },
  });
}

/** Ficha del paciente con su historial clínico. */
async function openPatient(id, session, refreshList) {
  const p = await api.get(`/patients/${id}`);
  const records = session.can('records:view') ? await api.get(`/patients/${id}/records`) : null;
  const canCreate = session.can('records:create');

  const close = modal({
    title: p.full_name, wide: true,
    body: `
      <div class="row small">
        <span class="badge badge--muted">Doc. ${esc(p.dni)}</span>
        <span class="badge badge--muted">Nac. ${fmtDate(p.birth_date)}</span>
        ${p.phone ? `<span class="badge badge--muted">📞 ${esc(p.phone)}</span>` : ''}
        ${p.allergies ? `<span class="badge badge--bad">⚠ Alergias: ${esc(p.allergies)}</span>` : ''}
        <span class="spacer"></span>
        ${session.can('patients:manage') ? '<button class="btn btn--ghost btn--sm" data-edit>Editar datos</button>' : ''}
      </div>

      ${records !== null ? `
      <div class="rino-cta mt">
        <div><b>📋 Evaluación para rinoplastia</b><small>Formato de la clínica en 16 secciones, se guarda en este historial y se imprime con el mismo diseño.</small></div>
        ${canCreate ? '<button class="btn btn--primary btn--sm" data-rino-new>+ Nueva evaluación</button>' : ''}
        <button class="btn btn--ghost btn--sm" data-rino-word>⬇ Formato Word</button>
      </div>` : ''}

      ${canCreate ? `
      <details class="card mt"><summary><b>+ Subir nuevo historial</b></summary>
        <form class="form-grid mt" id="rec-form" novalidate>
          <label class="full">Título / motivo de consulta <input name="title" required placeholder="Ej.: Evaluación para relleno de labios" /></label>
          <label class="full">Diagnóstico <textarea name="diagnosis"></textarea></label>
          <label class="full">Tratamiento indicado <textarea name="treatment"></textarea></label>
          <label class="full">Notas <textarea name="notes"></textarea></label>
          <label class="full">Archivo adjunto (PowerPoint, PDF, imagen, Word o Excel · máx. 25 MB)
            <input type="file" name="file" accept=".pptx,.ppt,.pdf,.jpg,.jpeg,.png,.docx,.doc,.xlsx,.xls" /></label>
          <div class="form-msg full"></div>
          <div class="full"><button class="btn btn--primary" type="submit">Guardar historial</button></div>
        </form>
      </details>` : ''}

      <h3 class="mt">Historial clínico</h3>
      ${records === null
        ? '<div class="alert">Tu rol no tiene acceso al contenido clínico (confidencialidad médica).</div>'
        : records.length ? `<div class="timeline">${records.map((r) => `
          <div class="timeline__item">
            <small>${fmtDateTime(r.created_at)} · ${esc(r.author_name)} (${esc(r.author_role)})</small>
            <div><b>${esc(r.title)}</b></div>
            ${r.diagnosis ? `<p><b>Diagnóstico:</b> ${esc(r.diagnosis)}</p>` : ''}
            ${r.treatment ? `<p><b>Tratamiento:</b> ${esc(r.treatment)}</p>` : ''}
            ${r.notes ? `<p class="muted">${esc(r.notes)}</p>` : ''}
            ${r.rino_id ? `<div class="row mt-sm"><button class="btn btn--primary btn--sm" data-rino-view="${r.rino_id}">📋 Ver ficha completa</button></div>` : ''}
            ${r.file_name ? attachmentCard(r) : ''}
          </div>`).join('')}</div>`
        : '<div class="empty">Sin historiales registrados</div>'}`,
    onMount(root, closeSelf) {
      root.querySelector('[data-edit]')?.addEventListener('click', () => {
        closeSelf(); patientForm(p, () => { refreshList(); openPatient(id, session, refreshList); });
      });
      loadThumbs(root);
      const reopen = () => { closeSelf(); refreshList(); openPatient(id, session, refreshList); };
      root.querySelector('[data-rino-new]')?.addEventListener('click', () => openRinoForm(p, null, session, reopen));
      root.querySelector('[data-rino-word]')?.addEventListener('click', downloadRinoTemplate);
      root.querySelectorAll('[data-rino-view]').forEach((b) => b.addEventListener('click', () => viewRino(p, Number(b.dataset.rinoView), session, reopen)));
      root.querySelectorAll('[data-att-view]').forEach((b) => b.addEventListener('click', () => viewAttachment(records.find((r) => r.id === Number(b.dataset.attView)))));
      root.querySelectorAll('[data-att-dl]').forEach((b) => b.addEventListener('click', () => openFile(`/records/${b.dataset.attDl}/link`, true)));

      const form = root.querySelector('#rec-form');
      form?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const msg = form.querySelector('.form-msg');
        msg.textContent = '';
        const fd = new FormData(form);
        if (!fd.get('file')?.size) fd.delete('file');
        try {
          await api.post(`/patients/${id}/records`, fd);
          toast('Historial guardado', 'ok');
          closeSelf(); refreshList(); openPatient(id, session, refreshList);
        } catch (err) { msg.textContent = err.message; }
      });
    },
  });
  return close;
}

/* ─────────── Adjuntos visibles ─────────── */

/** Tarjeta del adjunto: miniatura (portada del PPTX o la imagen) o ícono grande por tipo. */
function attachmentCard(r) {
  const kind = kindOfMime(r.file_mime);
  const pptx = r.file_name.toLowerCase().endsWith('.pptx');
  const canView = pptx || kind === 'pdf' || kind === 'img';
  return `<div class="attach">
    <button class="attach__cover" ${canView ? `data-att-view="${r.id}"` : `data-att-dl="${r.id}"`} aria-label="Abrir ${esc(r.file_name)}">
      ${pptx || kind === 'img' ? `<span data-thumb="/records/${r.id}/thumbnail" data-alt="Vista previa de ${esc(r.file_name)}">${coverHtml(kind)}</span>` : coverHtml(kind)}
    </button>
    <div class="attach__info"><span class="kind-badge ${KIND[kind].cls}">${KIND[kind].label}</span>
      <b title="${esc(r.file_name)}">${esc(r.file_name)}</b>
      <div class="row">${canView ? `<button class="btn btn--primary btn--sm" data-att-view="${r.id}">${pptx ? '▶ Ver presentación' : '👁 Ver'}</button>` : ''}
        <button class="btn btn--ghost btn--sm" data-att-dl="${r.id}">⬇ Descargar</button></div></div></div>`;
}

async function viewAttachment(r) {
  if (r.file_name.toLowerCase().endsWith('.pptx')) {
    try {
      const [o, thumb] = await Promise.all([api.get(`/records/${r.id}/outline`), api.blobUrl(`/records/${r.id}/thumbnail`)]);
      if (!o.slides.length) return openFile(`/records/${r.id}/link`, true);
      openSlides({ title: r.file_name, slides: o.slides, thumb, onDownload: () => openFile(`/records/${r.id}/link`, true) });
    } catch (e) { toast(e.message, 'bad'); }
    return;
  }
  openFile(`/records/${r.id}/link`);
}
