/**
 * @file js/sitio/visor.js
 * @description Ventana modal y visor de presentaciones de la página web pública.
 * Muestra la portada real de la presentación y cada diapositiva en texto (accesible:
 * navegable con teclado ← → y legible por lectores de pantalla), más botones para ver
 * el PDF o descargar el PPTX.
 */
import { esc, $, $$ } from './comun.js';

const KIND = { ppt: ['Presentación', 'PPT', '📊'], pdf: ['PDF', 'PDF', '📄'], doc: ['Documento', 'DOC', '📝'], xls: ['Hoja de cálculo', 'XLS', '📈'], img: ['Imagen', 'IMG', '🖼️'] };

/** Ventana modal simple (cierra con ✕, Esc o clic fuera). */
export function openModal(title, html, onMount) {
  const wrap = document.createElement('div');
  wrap.className = 'modal-backdrop';
  wrap.innerHTML = `<div class="modal" role="dialog" aria-modal="true" aria-label="${esc(title)}">
    <div class="modal__head"><h2>${esc(title)}</h2><button class="modal__x" data-close aria-label="Cerrar">✕</button></div>
    <div class="modal__body">${html}</div></div>`;
  const prev = document.activeElement;
  const close = () => { wrap.remove(); document.removeEventListener('keydown', onKey); prev?.focus?.(); };
  const onKey = (e) => { if (e.key === 'Escape') close(); };
  wrap.addEventListener('click', (e) => { if (e.target === wrap || e.target.closest('[data-close]')) close(); });
  document.addEventListener('keydown', onKey);
  document.body.append(wrap);
  onMount?.(wrap, close);
  (wrap.querySelector('[data-autofocus]') || wrap.querySelector('.modal__x')).focus();
  return close;
}

/** Tarjeta pública de una guía / presentación. */
export function guideCard(d) {
  const [label, ext, icon] = KIND[d.file_kind] || ['Archivo', '', '📁'];
  return `<article class="card guide reveal">
    <button class="guide__cover kind-${d.file_kind}" data-guide="${d.id}" aria-label="Ver ${esc(d.title)}">
      ${d.has_preview ? `<img src="/api/public/documents/${d.id}/thumbnail" alt="Portada de ${esc(d.title)}" loading="lazy" width="640" height="360" />`
        : `<span class="guide__icon" aria-hidden="true">${icon}</span><span class="guide__ext">${ext}</span>`}
      ${d.slide_count ? `<span class="guide__badge">${d.slide_count} diapositivas</span>` : ''}
    </button>
    <span class="chip ${d.file_kind === 'ppt' ? 'chip--gold' : ''}">${label}</span>
    <h3>${esc(d.title)}</h3>
    ${d.description ? `<p class="muted small">${esc(d.description)}</p>` : ''}
    <div class="guide__actions">
      <button class="btn btn--brand btn--sm" data-guide="${d.id}">${d.file_kind === 'ppt' ? '▶ Ver presentación' : '👁 Ver'}</button>
      <a class="btn btn--line btn--sm" href="/api/public/documents/${d.id}/file?download=true">⬇ Descargar</a>
    </div></article>`;
}

/** Conecta los botones [data-guide] de un contenedor. */
export function wireGuides(root, docs) {
  $$('[data-guide]', root).forEach((b) => b.addEventListener('click', () => openGuide(docs.find((d) => d.id === Number(b.dataset.guide)))));
}

export function openGuide(d) {
  if (d.file_kind !== 'ppt' || !d.outline) { window.open(`/api/public/documents/${d.id}/file`, '_blank', 'noopener'); return; }
  const slides = JSON.parse(d.outline);
  let i = 0;
  openModal(d.title, `<div class="viewer">
      <div class="viewer__stage" aria-live="polite"></div>
      <div class="viewer__bar">
        <button class="btn btn--line btn--sm" data-prev aria-label="Diapositiva anterior">←</button>
        <span class="viewer__count"></span>
        <button class="btn btn--brand btn--sm" data-next data-autofocus aria-label="Diapositiva siguiente">→</button>
      </div>
      <div class="viewer__dots">${slides.map((s) => `<button data-go="${s.n - 1}" title="${esc(s.title)}">${s.n}</button>`).join('')}</div>
      <div class="viewer__foot"><span class="small muted">Usa las flechas ← → del teclado.</span>
        <a class="btn btn--gold btn--sm" href="/api/public/documents/${d.id}/file?download=true">⬇ Descargar presentación</a></div></div>`,
  (root) => {
    const paint = () => {
      const s = slides[i];
      $('.viewer__stage', root).innerHTML = i === 0 && d.has_preview
        ? `<img src="/api/public/documents/${d.id}/thumbnail" alt="Portada: ${esc(s.title)}" />`
        : `<article class="slide ${i === 0 ? 'slide--cover' : ''}"><h3>${esc(s.title)}</h3>${s.lines.length ? `<ul>${s.lines.map((l) => `<li>${esc(l)}</li>`).join('')}</ul>` : ''}</article>`;
      $('.viewer__count', root).textContent = `${i + 1} / ${slides.length}`;
      $$('[data-go]', root).forEach((b, k) => b.classList.toggle('is-active', k === i));
      $('[data-prev]', root).disabled = i === 0;
      $('[data-next]', root).disabled = i === slides.length - 1;
    };
    const go = (k) => { i = Math.max(0, Math.min(slides.length - 1, k)); paint(); };
    $('[data-prev]', root).addEventListener('click', () => go(i - 1));
    $('[data-next]', root).addEventListener('click', () => go(i + 1));
    $$('[data-go]', root).forEach((b) => b.addEventListener('click', () => go(Number(b.dataset.go))));
    root.addEventListener('keydown', (e) => { if (e.key === 'ArrowRight') go(i + 1); if (e.key === 'ArrowLeft') go(i - 1); });
    paint();
  });
}
