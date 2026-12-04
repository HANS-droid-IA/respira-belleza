/**
 * @file files.js
 * @description Presentaciones y archivos más visibles y accesibles:
 *  - Tarjeta con miniatura real (portada del PPTX o la imagen) o ícono grande por tipo.
 *  - Visor de presentaciones: portada + diapositivas en texto navegables con ← → (accesible
 *    para lectores de pantalla y celulares, sin instalar PowerPoint).
 *  - PDF e imágenes se abren en una pestaña nueva con un enlace firmado de 2 minutos.
 */
import { api } from './api.js';
import { esc, modal, toast } from './ui.js';

/** Ícono, etiqueta y color por tipo de archivo. */
export const KIND = {
  ppt: { label: 'Presentación', ext: 'PPT', cls: 'kind--ppt', icon: '📊' },
  pdf: { label: 'PDF', ext: 'PDF', cls: 'kind--pdf', icon: '📄' },
  doc: { label: 'Documento Word', ext: 'DOC', cls: 'kind--doc', icon: '📝' },
  xls: { label: 'Hoja de cálculo', ext: 'XLS', cls: 'kind--xls', icon: '📈' },
  img: { label: 'Imagen', ext: 'IMG', cls: 'kind--img', icon: '🖼️' },
};

/** Tipo a partir del MIME guardado (adjuntos de historiales). */
export function kindOfMime(mime = '') {
  if (mime.includes('presentation') || mime.includes('powerpoint')) return 'ppt';
  if (mime === 'application/pdf') return 'pdf';
  if (mime.includes('word')) return 'doc';
  if (mime.includes('sheet') || mime.includes('excel')) return 'xls';
  if (mime.startsWith('image/')) return 'img';
  return 'doc';
}

export const fmtSize = (b) => (b >= 1048576 ? `${(b / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(b / 1024))} KB`);

/** Portada genérica (sin miniatura): bloque de color con el tipo. */
export const coverHtml = (kind) => `<div class="cover ${KIND[kind]?.cls || ''}" aria-hidden="true">
  <span class="cover__icon">${KIND[kind]?.icon || '📁'}</span><span class="cover__ext">${KIND[kind]?.ext || ''}</span></div>`;

/** Carga miniaturas protegidas en los <img data-thumb="/ruta">. */
export function loadThumbs(root) {
  root.querySelectorAll('[data-thumb]').forEach(async (holder) => {
    const url = await api.blobUrl(holder.dataset.thumb).catch(() => null);
    if (!url) return;
    const img = new Image();
    img.src = url;
    img.alt = holder.dataset.alt || '';
    img.className = 'cover__img';
    holder.replaceChildren(img);
  });
}

/** Abre PDF/imagen en pestaña nueva o descarga (Office) con enlace firmado. */
export async function openFile(linkPath, download = false) {
  // La pestaña se abre ANTES del await para que el navegador no la bloquee como ventana emergente.
  const win = download ? null : window.open('about:blank', '_blank');
  try {
    const { url } = await api.get(`${linkPath}?download=${download}`);
    if (win) win.location = url; else window.location.href = url;
  } catch (e) {
    win?.close();
    toast(e.message, 'bad');
  }
}

/**
 * Visor accesible de una presentación.
 * @param {{ title: string, slides: {n:number,title:string,lines:string[]}[], thumb?: string, onDownload?: Function }} o
 */
export function openSlides({ title, slides, thumb, onDownload }) {
  let i = 0;
  const total = slides.length;
  modal({
    title, wide: true,
    body: `<div class="viewer" tabindex="-1">
      <div class="viewer__stage" aria-live="polite"></div>
      <div class="viewer__bar">
        <button class="btn btn--ghost" data-prev aria-label="Diapositiva anterior">← Anterior</button>
        <span class="viewer__count"></span>
        <button class="btn btn--ghost" data-next aria-label="Diapositiva siguiente">Siguiente →</button>
      </div>
      <div class="viewer__thumbs">${slides.map((s) => `<button class="viewer__dot" data-go="${s.n - 1}" title="${esc(s.title)}">${s.n}</button>`).join('')}</div>
      <div class="modal__foot"><span class="small muted">Vista en texto de la presentación. Para ver el diseño original, descárgala y ábrela con PowerPoint.</span>
        ${onDownload ? '<button class="btn btn--primary" data-dl>⬇ Descargar PPTX</button>' : ''}</div></div>`,
    onMount(root) {
      const stage = root.querySelector('.viewer__stage');
      const paint = () => {
        const s = slides[i];
        stage.innerHTML = i === 0 && thumb
          ? `<img class="viewer__cover" src="${thumb}" alt="Portada: ${esc(s.title)}" />`
          : `<article class="slide ${i === 0 ? 'slide--cover' : ''}"><h3>${esc(s.title)}</h3>
              ${s.lines.length ? `<ul>${s.lines.map((l) => `<li>${esc(l)}</li>`).join('')}</ul>` : ''}</article>`;
        root.querySelector('.viewer__count').textContent = `Diapositiva ${i + 1} de ${total}`;
        root.querySelectorAll('.viewer__dot').forEach((d, k) => d.classList.toggle('is-active', k === i));
        root.querySelector('[data-prev]').disabled = i === 0;
        root.querySelector('[data-next]').disabled = i === total - 1;
      };
      const go = (k) => { i = Math.max(0, Math.min(total - 1, k)); paint(); };
      root.querySelector('[data-prev]').addEventListener('click', () => go(i - 1));
      root.querySelector('[data-next]').addEventListener('click', () => go(i + 1));
      root.querySelectorAll('[data-go]').forEach((b) => b.addEventListener('click', () => go(Number(b.dataset.go))));
      root.addEventListener('keydown', (e) => {
        if (e.key === 'ArrowRight') go(i + 1);
        if (e.key === 'ArrowLeft') go(i - 1);
      });
      root.querySelector('[data-dl]')?.addEventListener('click', onDownload);
      root.querySelector('.viewer').focus();
      paint();
    },
  });
}
