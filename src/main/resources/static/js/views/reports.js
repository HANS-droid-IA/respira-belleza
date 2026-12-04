/**
 * @file views/reports.js
 * @description Reportes comerciales y de agenda (fusión EstéticaPlus). Cada reporte se
 * arma en el servidor a partir de una plantilla clonada (patrón Prototype) y puede
 * descargarse en CSV (se abre directo en Excel).
 */
import { api } from '../api.js';
import { esc, table, toast, money } from '../ui.js';

/** Catálogo de reportes: endpoint, si usa fechas/agrupación, y qué columna graficar. */
const REPORTS = {
  ventas:    { label: 'Ventas por periodo',       url: '/reports/sales',          dates: true, group: true, bar: 'total' },
  vendedor:  { label: 'Ventas por vendedor',      url: '/reports/sales/by-seller', dates: true, bar: 'total' },
  top:       { label: 'Productos más vendidos',   url: '/reports/products/top',    dates: true, bar: 'unidades' },
  servicios: { label: 'Servicios más solicitados', url: '/reports/services',       dates: true, bar: 'citas' },
  citas:     { label: 'Citas por estado',         url: '/reports/appointments',    dates: true, bar: 'cantidad' },
  stock:     { label: 'Productos con stock bajo', url: '/reports/inventory',       extra: { low: '1' } },
};
const MONEY_COLS = new Set(['total', 'ingresos', 'ingreso_estimado', 'costo', 'precio_venta']);
const LABELS = {
  periodo: 'Periodo', cantidad_ventas: 'N.° ventas', total: 'Total', vendedor_id: 'ID', vendedor: 'Vendedor',
  producto_id: 'ID', sku: 'SKU', producto: 'Producto', unidades: 'Unidades', ingresos: 'Ingresos', estado: 'Estado',
  cantidad: 'Cantidad', servicio: 'Servicio', citas: 'Citas', atendidas: 'Atendidas', ingreso_estimado: 'Ingreso estimado',
  categoria: 'Categoría', stock: 'Stock', stock_minimo: 'Mínimo', costo: 'Costo', precio_venta: 'Precio venta', stock_bajo: 'Bajo',
};

export async function render(el, session, f = { type: 'ventas', group: 'DIA', from: '', to: '' }) {
  const def = REPORTS[f.type] || REPORTS.ventas;
  const params = { ...(def.extra || {}) };
  if (def.dates) { params.from = f.from; params.to = f.to; }
  if (def.group) params.group = f.group;
  const r = await api.get(def.url, params);

  const max = def.bar ? Math.max(1, ...r.rows.map((x) => Number(x[def.bar]) || 0)) : 0;
  const cols = r.columns.filter((c) => !c.endsWith('_id'));
  const sum = def.bar && MONEY_COLS.has(def.bar) ? r.rows.reduce((s, x) => s + Number(x[def.bar] || 0), 0) : null;

  el.innerHTML = `
    <div class="card">
      <form class="toolbar" id="r-form">
        <label>Reporte <select name="type">${Object.entries(REPORTS).map(([k, v]) =>
          `<option value="${k}" ${k === f.type ? 'selected' : ''}>${v.label}</option>`).join('')}</select></label>
        ${def.group ? `<label>Agrupar por <select name="group">
          ${['DIA', 'SEMANA', 'MES'].map((g) => `<option value="${g}" ${g === f.group ? 'selected' : ''}>${g[0] + g.slice(1).toLowerCase()}</option>`).join('')}
          </select></label>` : ''}
        ${def.dates ? `<label>Desde <input type="date" name="from" value="${esc(r.from)}" /></label>
          <label>Hasta <input type="date" name="to" value="${esc(r.to)}" /></label>` : ''}
        <button class="btn btn--ghost">Generar</button>
        <div class="spacer"></div>
        <button type="button" class="btn btn--primary" id="r-csv">⬇ Descargar CSV</button>
      </form>
    </div>
    <div class="card">
      <div class="card__head"><h3>${esc(r.title)}</h3>
        <span class="muted small">${def.dates ? `${esc(r.from)} → ${esc(r.to)} · ` : ''}${r.rows.length} fila(s)${sum !== null ? ` · Total ${money(sum)}` : ''}</span></div>
      ${table(r.rows, [
        ...cols.map((c) => ({
          label: LABELS[c] || c,
          cls: typeof r.rows[0]?.[c] === 'number' ? 'num' : '',
          render: (x) => fmt(c, x[c]),
        })),
        ...(def.bar ? [{ label: '', render: (x) => `<progress class="bar" max="${max}" value="${Number(x[def.bar]) || 0}"></progress>` }] : []),
      ], 'Sin datos en el periodo')}
    </div>`;

  el.querySelector('#r-form').addEventListener('submit', (e) => {
    e.preventDefault();
    render(el, session, { ...f, ...Object.fromEntries(new FormData(e.target).entries()) });
  });
  el.querySelector('#r-form [name=type]').addEventListener('change', (e) => render(el, session, { ...f, type: e.target.value }));
  el.querySelector('#r-csv').addEventListener('click', () => {
    const qs = new URLSearchParams(Object.entries({ ...params, format: 'csv' }).filter(([, v]) => v));
    api.download(`${def.url}?${qs}`, `${f.type}.csv`).catch((err) => toast(err.message, 'bad'));
  });
}

function fmt(col, v) {
  if (v === null || v === undefined) return '—';
  if (MONEY_COLS.has(col)) return money(v);
  if (typeof v === 'boolean') return v ? '<span class="badge badge--warn">Sí</span>' : 'No';
  return esc(v);
}
