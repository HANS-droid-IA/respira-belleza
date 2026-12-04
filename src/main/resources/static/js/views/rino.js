/**
 * @file views/rino.js
 * @description Ficha digital "Evaluación para rinoplastia" (formato FORMATO_RINO_RESPIRA_2026).
 * Las 16 secciones del formato se describen una sola vez en SECCIONES y con eso se generan:
 * el formulario (crear/editar), la vista de lectura y la hoja para imprimir.
 */
import { api } from '../api.js';
import { esc, modal, toast, fmtDate } from '../ui.js';
import { dniButtons, wireDni } from '../dni.js';
import { openFile } from '../files.js';

const SN = ['Sí', 'No'];
const CIVIL = ['Soltero(a)', 'Casado(a)', 'Conviviente', 'Divorciado(a)', 'Viudo(a)'];

/* Tipos: text · num · date · area · select · radio · checks · yn (Sí/No + detalle) · info · areas (tabla I–V) · esquema */
const SECCIONES = [
  { n: 1, t: 'Datos de afiliación', f: [
    { k: 'pac_nombre', l: 'Apellidos y nombres', w: 'full' },
    { k: 'pac_edad', l: 'Edad', t: 'num' }, { k: 'pac_sexo', l: 'Sexo', t: 'radio', o: ['M', 'F'] },
    { k: 'pac_dni', l: 'DNI' }, { k: 'pac_fn', l: 'Fecha de nacimiento', t: 'date' },
    { k: 'pac_domicilio', l: 'Domicilio', w: 'full' },
    { k: 'pac_procedencia', l: 'Procedencia' }, { k: 'pac_cel', l: 'Celular' },
    { k: 'pac_estado_civil', l: 'Estado civil', t: 'select', o: CIVIL }, { k: 'pac_ocupacion', l: 'Ocupación' }] },
  { n: 2, t: 'Datos del familiar', f: [
    { k: 'fam_dni', l: 'DNI', dni: true }, { k: 'fam_nombre', l: 'Apellidos y nombres', w: 'wide' },
    { k: 'fam_edad', l: 'Edad', t: 'num' }, { k: 'fam_sexo', l: 'Sexo', t: 'radio', o: ['M', 'F'] },
    { k: 'fam_parentesco', l: 'Parentesco', t: 'select', o: ['Padre', 'Madre', 'Hermano(a)', 'Hijo(a)', 'Cónyuge', 'Otro'] },
    { k: 'fam_fn', l: 'Fecha de nacimiento', t: 'date' },
    { k: 'fam_domicilio', l: 'Domicilio', w: 'full' },
    { k: 'fam_procedencia', l: 'Procedencia' }, { k: 'fam_cel', l: 'Celular' },
    { k: 'fam_estado_civil', l: 'Estado civil', t: 'select', o: CIVIL }, { k: 'fam_ocupacion', l: 'Ocupación' }] },
  { n: 3, t: 'Signos vitales · evaluación antropométrica · FUR', f: [
    { k: 'fc', l: 'FC (lpm)', t: 'num' }, { k: 'fr', l: 'FR (rpm)', t: 'num' }, { k: 'temp', l: 'T° (°C)', t: 'num' },
    { k: 'sato2', l: 'SatO₂ (%)', t: 'num' }, { k: 'peso', l: 'Peso (kg)', t: 'num' }, { k: 'talla', l: 'Talla (cm)', t: 'num' },
    { k: 'fur', l: 'FUR', t: 'date' }] },
  { n: 4, t: 'Antecedentes personales y psicológicos', f: [
    { k: 'cirugia_nasal', l: 'Cirugía nasal', t: 'yn' },
    { k: 'tr_nasal', l: 'Traumatismo nasal', t: 'yn' },
    { k: 'tr_nasal_grado', l: 'Grado del traumatismo', t: 'radio', o: ['Leve', 'Moderado', 'Severo'] },
    { k: 'tr_nasal_fecha', l: 'Fecha del traumatismo', t: 'date' },
    { k: 'ah_otros', l: 'Ácido hialurónico / otros', t: 'yn' }, { k: 'cefalea', l: 'Cefalea', t: 'yn' },
    { k: 'alergias', l: 'Alergias', t: 'yn' }, { k: 'otras_cirugias', l: 'Otras cirugías', t: 'yn' },
    { k: 'enfermedades', l: 'Enfermedades', t: 'yn' },
    { k: 'familia', l: 'Antecedentes familiares', t: 'checks', o: ['ACV', 'Infarto'] }, { k: 'familia_det', l: 'Detalle familiar' },
    { k: 'ansiedad', l: 'Ansiedad', t: 'yn' }, { k: 'depresion', l: 'Depresión', t: 'yn' }, { k: 'bullying', l: 'Bullying', t: 'yn' },
    { k: 'cigarro', l: 'Cigarro' }, { k: 'alcohol', l: 'Alcohol' }, { k: 'drogas', l: 'Drogas' },
    { k: 'suplementos', l: 'Suplementos (creatina, naturistas, energizantes) u otros', t: 'yn' },
    { k: 't_enf', l: 'Tiempo de enfermedad' }, { k: 'enfermedad', l: 'Enfermedad', w: 'wide' },
    { k: 'signos_sintomas', l: 'Signos y síntomas', t: 'area', w: 'full' }] },
  { n: 5, t: 'Procedimiento', f: [
    { k: 'abordaje', l: 'Abordaje', t: 'radio', o: ['Cerrado', 'Abierto'] },
    { k: 'tiempo_rino', l: 'Tiempo operatorio: rino US' }, { k: 'tiempo_costilla', l: 'Tiempo operatorio: costilla', def: '1 h' }] },
  { n: 6, t: 'Anestesia', f: [
    { k: 'anestesia', l: 'Tipo de anestesia', t: 'radio', o: ['General (con intubación)', 'Sedación (sin intubación)'], w: 'full' }] },
  { n: 7, t: 'Cobertura', f: [
    { k: 'cobertura', l: 'Incluye', t: 'checks', w: 'full', def: ['Gastos de clínica', 'Honorarios'], o: ['Gastos de clínica', 'Honorarios', 'QX tórax'] },
    { t: 'info', w: 'full', text: 'Gastos de clínica: sala de operaciones, sala de recuperación y materiales intraoperatorios. Honorarios: otorrinolaringólogo, anestesiólogo y equipo quirúrgico (+/- QX tórax).' }] },
  { n: 8, t: 'Filtros de seguridad', f: [
    { k: 'controles', l: 'Controles', t: 'checks', w: 'full', o: ['Día 7', 'Día 15', 'Día 30', 'Mes 3', 'Mes 6', 'Año 1'], def: ['Día 7', 'Día 15', 'Día 30', 'Mes 3', 'Mes 6', 'Año 1'] },
    { k: 'lugar_sop', l: 'Lugar SOP', w: 'wide', def: 'Clínica Confía Salud (sugerido)' },
    { k: 'examenes', l: 'Exámenes prequirúrgicos', t: 'checks', w: 'full', o: ['Historia clínica', 'Laboratorio', 'EKG', 'Riesgo quirúrgico'] }] },
  { n: 9, t: 'Programación de cirugía', f: [
    { k: 'fecha_cirugia', l: 'Fecha de cirugía', t: 'date' },
    { k: 'adelanto', l: 'Adelanto S/ (no reembolsable)', t: 'num', def: '1000' },
    { k: 'adelanto_pagado', l: 'Adelanto pagado', t: 'radio', o: SN },
    { t: 'info', w: 'full', text: 'Cancelación del saldo un día antes de la cirugía. Derecho a 01 reprogramación dentro de los 2 meses siguientes; no se reprograma un día antes de la cirugía.' }] },
  { n: 10, t: 'Métodos de pago', f: [
    { k: 'metodo_pago', l: 'Métodos de pago', t: 'checks', w: 'full', o: ['Efectivo', 'Yape / Plin', 'Transferencia BCP', 'Transferencia BBVA', 'Tarjeta crédito / débito'] }] },
  { n: 11, t: 'Características faciales y de la nariz', f: [
    { k: 'punta_caida', l: 'Punta caída', t: 'radio', o: SN },
    { k: 'punta_proyeccion', l: 'Proyección de punta', t: 'radio', o: ['Hiper', 'Normo', 'Hipo'] },
    { k: 'columela', l: 'Columela', t: 'radio', o: ['Retraída', 'Colgante', 'Normal'] },
    { k: 'giba', l: 'Dorso: giba', t: 'radio', o: ['Pequeña', 'Mediana', 'Grande'] },
    { k: 'dorso_eje', l: 'Dorso', t: 'radio', o: ['Laterorrinea', 'Recto', 'Asimétrico'] },
    { k: 'raiz', l: 'Raíz', t: 'radio', o: ['Normal', 'Alta', 'Baja'] },
    { k: 'ah', l: 'Ácido hialurónico (AH)', t: 'radio', o: SN },
    { k: 'ah_zonas', l: 'Zonas con AH', t: 'checks', o: ['Raíz', 'Dorso', 'Punta', 'Base'] },
    { k: 'elasticidad', l: 'Elasticidad de piel', t: 'radio', o: ['Poca', 'Media', 'Alta'] },
    { k: 'grosor', l: 'Grosor de piel', t: 'radio', o: ['Gruesa', 'Intermedia', 'Delgada'] },
    { k: 'asimetria', l: 'Asimetría facial y de fosas', t: 'radio', o: SN },
    { k: 'cartilago', l: 'Cartílago nasal', t: 'radio', o: ['Débil', 'Intermedio', 'Fuerte'] },
    { k: 'cartilago_desviado', l: 'Cartílago desviado', t: 'radio', o: SN }] },
  { n: 12, t: 'Aspectos médicos', f: [
    { k: 'tabique_desviado', l: 'Desviación del tabique', t: 'radio', o: SN },
    { t: 'areas', w: 'full' },
    { k: 'espolon_der', l: 'Espolón inferior derecho', t: 'radio', o: ['Pequeño', 'Normal', 'Grande'] },
    { k: 'espolon_izq', l: 'Espolón inferior izquierdo', t: 'radio', o: ['Pequeño', 'Normal', 'Grande'] },
    { k: 'cornetes', l: 'Cornetes', t: 'radio', o: ['Hipertróficos', 'Normotróficos'] },
    { k: 'colapso_interno', l: 'Colapso valvular interno', t: 'checks', o: ['Der', 'Izq'] },
    { k: 'colapso_externo', l: 'Colapso valvular externo', t: 'checks', o: ['Der', 'Izq'] },
    { t: 'esquema', w: 'full' }] },
  { n: 13, t: 'Plan quirúrgico', f: [
    { k: 'cartilago_requerido', l: 'Cartílago requerido', t: 'checks', w: 'full', o: ['Septal', 'Costal', 'Auricular derecho', 'Auricular izquierdo'] },
    { k: 'plan', l: 'Plan (paso a paso)', t: 'area', w: 'full' },
    { k: 'plan_variaciones', l: 'Variaciones del plan', t: 'area', w: 'full' }] },
  { n: 14, t: 'Posibles riesgos', f: [
    { t: 'info', w: 'full', text: 'Sangrado post QX, perforación septal, infecciones, fibrosis, retracción cicatricial, necrosis de tejidos blandos, lesión pleural y otros consignados en los consentimientos informados.' },
    { k: 'riesgos_explicados', l: 'Riesgos explicados al paciente', t: 'radio', o: SN },
    { k: 'consentimiento', l: 'Consentimiento informado firmado', t: 'radio', o: SN }] },
  { n: 15, t: 'Precio', f: [
    { k: 'precio', l: 'Precio total (S/)', t: 'num' },
    { t: 'info', w: 'wide', text: 'Validez del precio: 6 meses desde el día de la consulta.', validez: true }] },
  { n: 16, t: 'Requisitos', f: [
    { k: 'requisitos', l: 'Requisitos cumplidos', t: 'checks', w: 'full', stack: true, o: [
      'Expectativas realistas explicadas (biomateriales, cicatrización – inflamación, asimetrías, movimiento de cartílago: retoque con costo según escenario)',
      'Firma de familiar de primer grado (padres, hermanos o hijos mayores de edad)',
      'Psicología: informe de salud mental (Dr. Rodríguez 918669364)',
      'Cualidades: paciencia, ansiedad y depresión (acompañamiento por psicología)'] }] },
];

const AREAS = ['I', 'II', 'III', 'IV', 'V'];
const areaKeys = (r) => [`area_${r.toLowerCase()}_lado`, `area_${r.toLowerCase()}_zona`];
const ESQUEMA = '/img/rino-esquema-basal.png';

/* ───────── utilidades ───────── */

const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'America/Lima' });
const ageFrom = (iso) => {
  if (!iso) return '';
  const b = new Date(`${iso}T12:00:00`), n = new Date();
  let a = n.getFullYear() - b.getFullYear();
  if (n.getMonth() < b.getMonth() || (n.getMonth() === b.getMonth() && n.getDate() < b.getDate())) a--;
  return a >= 0 && a < 130 ? String(a) : '';
};
const plus6Months = (iso) => {
  if (!iso) return '';
  const d = new Date(`${iso}T12:00:00`);
  d.setMonth(d.getMonth() + 6);
  return d.toLocaleDateString('es-PE', { day: '2-digit', month: '2-digit', year: 'numeric' });
};
const arr = (v) => (Array.isArray(v) ? v : v ? [v] : []);
const val = (d, k) => (Array.isArray(d[k]) ? d[k].join(', ') : d[k] ?? '');
const showDate = (v) => (v && /^\d{4}-\d{2}-\d{2}$/.test(v) ? fmtDate(v) : v);

/* ───────── formulario ───────── */

function control(f, d) {
  const v = d[f.k] ?? '';
  const id = `rn-${f.k}`;
  switch (f.t) {
    case 'num': return `<input id="${id}" name="${f.k}" inputmode="decimal" value="${esc(v)}" />`;
    case 'date': return `<input id="${id}" type="date" name="${f.k}" value="${esc(v)}" />`;
    case 'area': return `<textarea id="${id}" name="${f.k}" rows="3">${esc(v)}</textarea>`;
    case 'select': return `<select id="${id}" name="${f.k}"><option value="">—</option>${f.o.map((o) =>
      `<option ${o === v ? 'selected' : ''}>${esc(o)}</option>`).join('')}</select>`;
    case 'radio': return `<span class="chips">${f.o.map((o) => `<label class="chip"><input type="radio" name="${f.k}" value="${esc(o)}" ${o === v ? 'checked' : ''} /><span>${esc(o)}</span></label>`).join('')}</span>`;
    case 'checks': return `<span class="chips ${f.stack ? 'chips--stack' : ''}">${f.o.map((o) => `<label class="chip"><input type="checkbox" name="${f.k}" value="${esc(o)}" ${arr(d[f.k]).includes(o) ? 'checked' : ''} /><span>${esc(o)}</span></label>`).join('')}</span>`;
    case 'yn': return `<span class="yn"><span class="chips">${SN.map((o) => `<label class="chip"><input type="radio" name="${f.k}" value="${o}" ${o === v ? 'checked' : ''} /><span>${o}</span></label>`).join('')}</span>
      <input name="${f.k}_det" placeholder="Detalle" value="${esc(d[`${f.k}_det`] ?? '')}" /></span>`;
    default: return `<input id="${id}" name="${f.k}" value="${esc(v)}" ${f.dni ? 'inputmode="numeric" maxlength="8" placeholder="8 dígitos: completa el nombre"' : ''} />`;
  }
}

function field(f, d, canLookup) {
  const w = f.w ? ` rino-f--${f.w}` : '';
  if (f.t === 'info') {
    return `<p class="rino-info${w}">${esc(f.text)}${f.validez ? ' <b data-validez></b>' : ''}</p>`;
  }
  if (f.t === 'areas') {
    return `<div class="rino-f${w}"><span class="rino-l">Áreas del tabique</span><table class="rino-areas"><thead><tr><th>Área</th><th>Lado</th><th>Ubicación</th></tr></thead><tbody>
      ${AREAS.map((r) => { const [kl, kz] = areaKeys(r); return `<tr><th>${r}</th>
        <td>${control({ k: kl, t: 'checks', o: ['Der', 'Izq'] }, d)}</td><td>${control({ k: kz, t: 'checks', o: ['Techo', 'Inter', 'Piso'] }, d)}</td></tr>`; }).join('')}
      </tbody></table></div>`;
  }
  if (f.t === 'esquema') {
    return `<div class="rino-f${w} rino-esquema"><img src="${ESQUEMA}" alt="Esquema nasal (vista basal) para referencia" />
      <label class="rino-f"><span class="rino-l">Observaciones / hallazgos de la exploración</span>${control({ k: 'hallazgos', t: 'area' }, d)}</label></div>`;
  }
  const extra = f.dni && canLookup ? `<span class="row nowrap">${dniButtons(false)}</span>` : '';
  const tag = ['radio', 'checks', 'yn'].includes(f.t) ? 'div' : 'label';
  return `<${tag} class="rino-f${w}"><span class="rino-l">${esc(f.l)}</span>${f.dni ? `<span class="row nowrap">${control(f, d)}${extra}</span>` : control(f, d)}</${tag}>`;
}

/** Valores por defecto de una ficha nueva: datos del paciente + opciones habituales del formato. */
function defaults(p) {
  const d = { fecha: today(), pac_nombre: p.full_name, pac_dni: p.dni, pac_fn: p.birth_date || '', pac_edad: ageFrom(p.birth_date), pac_cel: p.phone || '' };
  SECCIONES.forEach((s) => s.f.forEach((f) => { if (f.k && f.def !== undefined) d[f.k] = f.def; }));
  if (p.allergies) { d.alergias = 'Sí'; d.alergias_det = p.allergies; }
  return d;
}

function readForm(form) {
  const fd = new FormData(form);
  const out = {};
  for (const k of new Set(fd.keys())) {
    const all = fd.getAll(k).map((x) => String(x).trim()).filter(Boolean);
    if (!all.length) continue;
    const isCheck = form.querySelector(`input[type=checkbox][name="${k}"]`);
    out[k] = isCheck ? all : all[0];
  }
  return out;
}

/**
 * Abre el formulario (nuevo o edición).
 * @param {object} p paciente · @param {object|null} ev evaluación existente · @param {Function} onSaved
 */
export function openRinoForm(p, ev, session, onSaved) {
  const d = ev ? JSON.parse(ev.data || '{}') : defaults(p);
  const canLookup = session.can('identity:lookup');
  modal({
    title: ev ? 'Editar evaluación para rinoplastia' : 'Nueva evaluación para rinoplastia', wide: true, sticky: true,   // un clic fuera no borra lo escrito
    body: `<form class="rino" novalidate>
      <div class="rino-top">
        <img src="/img/rino-isotipo.png" alt="" />
        <div><b>EVALUACIÓN PARA RINOPLASTIA</b><small>${esc(p.full_name)} · Doc. ${esc(p.dni)}</small></div>
        <label class="rino-fecha">Fecha <input type="date" name="fecha" value="${esc(d.fecha || today())}" required /></label>
      </div>
      <nav class="rino-nav">${SECCIONES.map((s) => `<a href="#rino-s${s.n}" data-goto="${s.n}">${s.n}</a>`).join('')}</nav>
      ${SECCIONES.map((s) => `<section class="rino-sec" id="rino-s${s.n}">
        <h4><span>${s.n}</span>${esc(s.t)}</h4>
        <div class="rino-grid">${s.f.map((f) => field(f, d, canLookup)).join('')}</div>
        ${s.n === 2 ? '<div class="form-msg"></div>' : ''}
        ${s.n === 3 ? '<p class="rino-info" data-imc></p>' : ''}
      </section>`).join('')}
      <div class="rino-foot">
        <div class="rino-msg"></div>
        <button type="button" class="btn btn--ghost" data-close>Cancelar</button>
        <button class="btn btn--primary" type="submit">${ev ? 'Guardar cambios' : 'Guardar evaluación'}</button>
      </div>
    </form>`,
    onMount(root, close) {
      const form = root.querySelector('form');
      if (canLookup) wireDni(form, { dni: 'fam_dni', name: 'fam_nombre' });
      form.querySelectorAll('[data-goto]').forEach((a) => a.addEventListener('click', (e) => {
        e.preventDefault();
        form.querySelector(`#rino-s${a.dataset.goto}`)?.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }));
      // Edad automática a partir de la fecha de nacimiento
      [['pac_fn', 'pac_edad'], ['fam_fn', 'fam_edad']].forEach(([fn, ed]) => form.elements[fn]?.addEventListener('change', () => {
        const a = ageFrom(form.elements[fn].value); if (a) form.elements[ed].value = a;
      }));
      // IMC y validez del precio en vivo
      const imc = form.querySelector('[data-imc]');
      const validez = form.querySelector('[data-validez]');
      const live = () => {
        const kg = parseFloat(String(form.elements.peso.value).replace(',', '.'));
        const cm = parseFloat(String(form.elements.talla.value).replace(',', '.'));
        imc.textContent = kg > 0 && cm > 0 ? `IMC: ${(kg / ((cm / 100) ** 2)).toFixed(1)}` : '';
        validez.textContent = form.elements.fecha.value ? `Válido hasta el ${plus6Months(form.elements.fecha.value)}.` : '';
      };
      form.addEventListener('input', live); live();

      form.addEventListener('submit', async (e) => {
        e.preventDefault();
        const msg = form.querySelector('.rino-msg');
        msg.textContent = '';
        const btn = form.querySelector('[type=submit]');
        btn.disabled = true;
        try {
          const data = readForm(form);
          const saved = ev ? await api.put(`/rino/${ev.id}`, { data }) : await api.post(`/patients/${p.id}/rino`, { data });
          toast('Evaluación guardada en el historial', 'ok');
          close(); onSaved?.(saved);
        } catch (err) { msg.textContent = err.message; btn.disabled = false; }
      });
    },
  });
}

/* ───────── lectura e impresión ───────── */

function readOnlyValue(f, d) {
  if (f.t === 'yn') return [d[f.k], d[`${f.k}_det`]].filter(Boolean).join(' — ');
  if (f.t === 'date') return showDate(d[f.k]);
  return val(d, f.k);
}

function sheetHtml(p, ev, d) {
  const sec = SECCIONES.map((s) => {
    const rows = s.f.map((f) => {
      if (f.t === 'info') return `<p class="sheet-info">${esc(f.text)}${f.validez && d.fecha ? ` Válido hasta el ${plus6Months(d.fecha)}.` : ''}</p>`;
      if (f.t === 'areas') {
        const any = AREAS.some((r) => areaKeys(r).some((k) => d[k]));
        return any ? `<table class="sheet-areas"><tr><th>Área</th><th>Lado</th><th>Ubicación</th></tr>${AREAS.map((r) => {
          const [kl, kz] = areaKeys(r); return `<tr><th>${r}</th><td>${esc(val(d, kl)) || '—'}</td><td>${esc(val(d, kz)) || '—'}</td></tr>`; }).join('')}</table>` : '';
      }
      if (f.t === 'esquema') return d.hallazgos ? `<div class="sheet-row sheet-row--full"><span>Hallazgos</span><b>${esc(d.hallazgos)}</b></div>` : '';
      const v = readOnlyValue(f, d);
      if (!v) return '';
      return `<div class="sheet-row ${['area'].includes(f.t) || f.w === 'full' ? 'sheet-row--full' : ''}"><span>${esc(f.l)}</span><b>${esc(v)}</b></div>`;
    }).join('');
    const extra = s.n === 3 && d.peso && d.talla ? `<div class="sheet-row"><span>IMC</span><b>${(parseFloat(d.peso) / ((parseFloat(d.talla) / 100) ** 2)).toFixed(1)}</b></div>` : '';
    return `<section class="sheet-sec"><h4><span>${s.n}</span>${esc(s.t)}</h4><div class="sheet-grid">${rows || ''}${extra}${rows || extra ? '' : '<p class="sheet-empty">Sin datos</p>'}</div></section>`;
  }).join('');
  return `<article class="sheet">
    <header class="sheet-head"><img src="/img/rino-isotipo.png" alt="" /><h2>EVALUACIÓN PARA RINOPLASTIA</h2>
      <div class="sheet-fecha">Fecha: <b>${fmtDate(d.fecha || ev.eval_date)}</b></div></header>
    <p class="sheet-meta">${esc(p.full_name)} · Doc. ${esc(p.dni)} · Evaluado por ${esc(ev.created_by_name)}${ev.updated_by_name ? ` · Última edición: ${esc(ev.updated_by_name)}` : ''}</p>
    ${sec}
    <footer class="sheet-firmas"><div>Firma del paciente</div><div>Firma del familiar</div><div>Firma y sello del médico</div></footer>
  </article>`;
}

/** Imprime la hoja (o la guarda como PDF desde el diálogo del navegador). */
function printSheet(html) {
  document.getElementById('print-sheet')?.remove();
  const box = document.createElement('div');
  box.id = 'print-sheet';
  box.innerHTML = html;
  document.body.appendChild(box);
  document.body.classList.add('print-mode');
  const done = () => { document.body.classList.remove('print-mode'); box.remove(); window.removeEventListener('afterprint', done); };
  window.addEventListener('afterprint', done);
  setTimeout(() => window.print(), 150);           // deja cargar las imágenes de la hoja
}

/** Descarga el formato Word original en blanco (biblioteca de documentos). */
export const downloadRinoTemplate = () => openFile('/rino/formato-word', true);

/** Vista de lectura de una evaluación, con editar / imprimir / formato Word. */
export async function viewRino(p, rinoId, session, onChanged) {
  let ev;
  try { ev = await api.get(`/rino/${rinoId}`); } catch (e) { toast(e.message, 'bad'); return; }
  const d = JSON.parse(ev.data || '{}');
  const html = sheetHtml(p, ev, d);
  modal({
    title: 'Evaluación para rinoplastia', wide: true,
    body: `<div class="row rino-actions">
        ${session.can('records:create') ? '<button class="btn btn--primary btn--sm" data-edit>✏️ Editar</button>' : ''}
        <button class="btn btn--ghost btn--sm" data-print>🖨 Imprimir / PDF</button>
        <button class="btn btn--ghost btn--sm" data-word>⬇ Formato Word en blanco</button></div>
      ${html}`,
    onMount(root, close) {
      root.querySelector('[data-edit]')?.addEventListener('click', () => { close(); openRinoForm(p, ev, session, () => { onChanged?.(); }); });
      root.querySelector('[data-print]').addEventListener('click', () => printSheet(html));
      root.querySelector('[data-word]').addEventListener('click', downloadRinoTemplate);
    },
  });
}
