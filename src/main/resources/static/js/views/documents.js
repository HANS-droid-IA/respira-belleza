/**
 * @file views/documents.js
 * @description Biblioteca de presentaciones y documentos (intranet).
 *  - Tarjetas grandes con la PORTADA real de cada PPTX (o ícono por tipo), número de
 *    diapositivas, categoría y si está publicada en la página web.
 *  - "Ver presentación": visor accesible diapositiva por diapositiva (← →).
 *  - PDF/imágenes se abren en una pestaña nueva; Office se descarga.
 *  - Gerencia, administración y médicos suben, publican en la web o retiran archivos.
 */
import { api } from '../api.js';
import { esc, modal, toast, confirmDialog, fmtDate } from '../ui.js';
import { KIND, coverHtml, loadThumbs, openFile, openSlides, fmtSize } from '../files.js';

const TABS = [['', 'Todos'], ['ppt', '📊 Presentaciones'], ['pdf', '📄 PDF'], ['doc', '📝 Word'], ['xls', '📈 Excel'], ['img', '🖼️ Imágenes']];
const CATEGORIES = ['Guías para pacientes', 'Protocolos', 'Capacitación', 'Formatos', 'General'];

export async function render(el, session, f = { kind: '', q: '', category: '' }) {
  const manage = session.can('docs:manage');
  const { items, categories } = await api.get('/documents', f);
  const presentations = items.filter((d) => d.file_kind === 'ppt').length;

  el.innerHTML = `
    <div class="card docs-head">
      <div>
        <h2>Documentos y presentaciones</h2>
        <p class="muted">${items.length} archivo(s) · ${presentations} presentación(es). Las marcadas con 🌐 también aparecen en la página web para pacientes.</p>
      </div>
      ${manage ? '<button class="btn btn--primary btn--lg" id="d-new">⬆ Subir presentación o documento</button>' : ''}
    </div>
    <div class="card">
      <div class="toolbar">
        <div class="tabs" id="d-tabs">${TABS.map(([k, l]) => `<button class="${f.kind === k ? 'active' : ''}" data-kind="${k}">${l}</button>`).join('')}</div>
        <div class="spacer"></div>
        <select id="d-cat" aria-label="Categoría"><option value="">Todas las categorías</option>
          ${categories.map((c) => `<option ${c === f.category ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select>
        <form id="d-search" class="row"><input name="q" placeholder="Buscar en títulos y en el texto de las diapositivas" value="${esc(f.q || '')}" />
          <button class="btn btn--ghost">Buscar</button></form>
      </div>
    </div>
    <div class="doc-grid">
      ${items.map((d) => docCard(d, manage)).join('') || '<div class="empty">No hay documentos con ese criterio</div>'}
    </div>`;

  loadThumbs(el);
  const refresh = (nf = f) => render(el, session, nf);
  const byId = (id) => items.find((d) => d.id === Number(id));
  el.querySelectorAll('[data-kind]').forEach((b) => b.addEventListener('click', () => refresh({ ...f, kind: b.dataset.kind })));
  el.querySelector('#d-cat').addEventListener('change', (e) => refresh({ ...f, category: e.target.value }));
  el.querySelector('#d-search').addEventListener('submit', (e) => { e.preventDefault(); refresh({ ...f, q: e.target.q.value }); });
  el.querySelector('#d-new')?.addEventListener('click', () => uploadForm(categories, () => refresh()));
  el.querySelectorAll('[data-view]').forEach((b) => b.addEventListener('click', () => view(byId(b.dataset.view))));
  el.querySelectorAll('[data-dl]').forEach((b) => b.addEventListener('click', () => openFile(`/documents/${b.dataset.dl}/link`, true)));
  el.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () => editForm(byId(b.dataset.edit), categories, () => refresh())));
  el.querySelectorAll('[data-del]').forEach((b) => b.addEventListener('click', async () => {
    const d = byId(b.dataset.del);
    if (!(await confirmDialog(`¿Retirar «${d.title}» de la biblioteca${d.audience === 'publico' ? ' y de la página web' : ''}?`, 'Retirar'))) return;
    try { await api.del(`/documents/${d.id}`); toast('Documento retirado', 'ok'); refresh(); } catch (e) { toast(e.message, 'bad'); }
  }));
}

function docCard(d, manage) {
  const k = KIND[d.file_kind];
  const viewable = d.file_kind === 'ppt' ? Boolean(d.outline) : ['pdf', 'img'].includes(d.file_kind);
  return `<article class="doc-card">
    <button class="doc-card__cover" ${viewable ? `data-view="${d.id}"` : `data-dl="${d.id}"`} aria-label="Abrir ${esc(d.title)}">
      ${d.has_preview ? `<span data-thumb="/documents/${d.id}/thumbnail" data-alt="Portada de ${esc(d.title)}">${coverHtml(d.file_kind)}</span>` : coverHtml(d.file_kind)}
      ${d.slide_count ? `<span class="doc-card__slides">${d.slide_count} diapositivas</span>` : ''}
      ${d.audience === 'publico' ? '<span class="doc-card__web" title="Publicado en la página web">🌐 En la web</span>' : ''}
    </button>
    <div class="doc-card__body">
      <div class="row"><span class="kind-badge ${k.cls}">${k.label}</span><span class="small muted">${esc(d.category)}</span></div>
      <h3>${esc(d.title)}</h3>
      ${d.description ? `<p class="small">${esc(d.description)}</p>` : ''}
      <p class="small muted">${esc(d.file_name)} · ${fmtSize(d.file_size)} · ${fmtDate(d.created_at)}${d.uploaded_by_name ? ` · ${esc(d.uploaded_by_name)}` : ''}</p>
      <div class="doc-card__actions">
        ${viewable ? `<button class="btn btn--primary btn--sm" data-view="${d.id}">${d.file_kind === 'ppt' ? '▶ Ver presentación' : '👁 Abrir'}</button>` : ''}
        <button class="btn btn--ghost btn--sm" data-dl="${d.id}">⬇ Descargar</button>
        ${manage ? `<button class="btn btn--ghost btn--sm" data-edit="${d.id}">Editar</button>
          <button class="btn btn--ghost btn--sm" data-del="${d.id}" aria-label="Retirar">🗑</button>` : ''}
      </div>
    </div></article>`;
}

async function view(d) {
  if (d.file_kind !== 'ppt') return openFile(`/documents/${d.id}/link`);
  const slides = JSON.parse(d.outline || '[]');
  const thumb = d.has_preview ? await api.blobUrl(`/documents/${d.id}/thumbnail`) : null;
  openSlides({ title: d.title, slides, thumb, onDownload: () => openFile(`/documents/${d.id}/link`, true) });
}

const categoryField = (categories, value = '') => `
  <label>Categoría <input name="category" list="d-cats" value="${esc(value)}" placeholder="Ej.: Guías para pacientes" />
    <datalist id="d-cats">${[...new Set([...CATEGORIES, ...categories])].map((c) => `<option value="${esc(c)}">`).join('')}</datalist></label>`;

const audienceField = (value = 'personal') => `
  <label>¿Quién puede verlo? <select name="audience">
    <option value="personal" ${value === 'personal' ? 'selected' : ''}>👥 Solo el personal (intranet)</option>
    <option value="publico" ${value === 'publico' ? 'selected' : ''}>🌐 Personal y pacientes (página web)</option></select></label>`;

function uploadForm(categories, onDone) {
  modal({
    title: 'Subir presentación o documento',
    body: `<form class="form-grid" novalidate>
      <label class="full dropzone">
        <span class="dropzone__icon" aria-hidden="true">📊</span>
        <b>Elige una presentación (PPTX/PPT), PDF, Word, Excel o imagen</b>
        <span class="small muted">Máx. 25 MB. Las presentaciones PPTX muestran su portada y el texto de cada diapositiva.</span>
        <input type="file" name="file" required accept=".pptx,.ppt,.pdf,.docx,.doc,.xlsx,.xls,.jpg,.jpeg,.png" />
        <span class="small" data-chosen></span>
      </label>
      <label class="full">Título <input name="title" required maxlength="150" /></label>
      ${categoryField(categories)}
      ${audienceField()}
      <label class="full">Descripción <textarea name="description" maxlength="500" rows="2"></textarea></label>
      <div class="form-msg full"></div>
      <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
        <button class="btn btn--primary" type="submit">Subir</button></div></form>`,
    onMount(root, close) {
      const form = root.querySelector('form');
      form.file.addEventListener('change', () => {
        const file = form.file.files[0];
        if (!file) return;
        root.querySelector('[data-chosen]').textContent = `📎 ${file.name} · ${(file.size / 1048576).toFixed(1)} MB`;
        if (!form.title.value) form.title.value = file.name.replace(/\.[^.]+$/, '').replace(/[-_]+/g, ' ');
      });
      form.addEventListener('submit', async (e) => {
        e.preventDefault();
        const msg = form.querySelector('.form-msg');
        const btn = form.querySelector('[type=submit]');
        msg.textContent = '';
        if (!form.file.files[0]) { msg.textContent = 'Selecciona un archivo'; return; }
        btn.disabled = true; btn.textContent = 'Subiendo…';
        try {
          const d = await api.post('/documents', new FormData(form));
          close();
          toast(d.file_kind === 'ppt' && d.slide_count ? `Presentación subida: ${d.slide_count} diapositivas` : 'Documento subido', 'ok');
          onDone();
        } catch (err) { msg.textContent = err.message; btn.disabled = false; btn.textContent = 'Subir'; }
      });
    },
  });
}

function editForm(d, categories, onDone) {
  modal({
    title: `Editar · ${d.title}`,
    body: `<form class="form-grid" novalidate>
      <label class="full">Título <input name="title" required maxlength="150" value="${esc(d.title)}" /></label>
      ${categoryField(categories, d.category)}
      ${audienceField(d.audience)}
      <label class="full">Descripción <textarea name="description" maxlength="500" rows="2">${esc(d.description || '')}</textarea></label>
      <div class="form-msg full"></div>
      <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
        <button class="btn btn--primary" type="submit">Guardar</button></div></form>`,
    onMount(root, close) {
      root.querySelector('form').addEventListener('submit', async (e) => {
        e.preventDefault();
        try {
          await api.patch(`/documents/${d.id}`, Object.fromEntries(new FormData(e.target).entries()));
          close(); toast('Documento actualizado', 'ok'); onDone();
        } catch (err) { e.target.querySelector('.form-msg').textContent = err.message; }
      });
    },
  });
}
