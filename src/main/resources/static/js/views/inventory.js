/**
 * @file views/inventory.js
 * @description Almacén: productos, alertas de stock/vencimiento y kardex.
 */
import { api } from '../api.js';
import { esc, table, modal, bindForm, toast, money, fmtDate, fmtDateTime } from '../ui.js';

export async function render(el, session, f = { q: '', low: '' }) {
  const [rows, stats] = await Promise.all([api.get('/products', f), api.get('/products/stats')]);
  const manage = session.can('inventory:manage');
  const consume = session.can('inventory:consume');

  el.innerHTML = `
    <div class="grid grid--stats">
      <div class="card stat"><div class="stat__label">Productos</div><div class="stat__value">${stats.products || 0}</div></div>
      <div class="card stat ${stats.low_stock ? 'stat--warn' : ''}"><div class="stat__label">Stock bajo</div><div class="stat__value">${stats.low_stock || 0}</div></div>
      ${manage ? `<div class="card stat"><div class="stat__label">Valor del almacén</div><div class="stat__value">${money(stats.total_value)}</div></div>` : ''}
    </div>
    <div class="card">
      <form class="toolbar" id="i-filter">
        <input name="q" placeholder="Buscar por nombre, SKU o categoría" value="${esc(f.q)}" />
        <label class="row"><input type="checkbox" name="low" value="1" ${f.low ? 'checked' : ''} /> Solo stock bajo</label>
        <button class="btn btn--ghost">Filtrar</button>
        <div class="spacer"></div>
        <button type="button" class="btn btn--ghost" id="i-kardex">Kardex</button>
        ${manage ? '<button type="button" class="btn btn--primary" id="i-new">+ Producto</button>' : ''}
      </form>
    </div>
    <div class="card">
      ${table(rows, [
        { label: 'SKU', render: (r) => `<code>${esc(r.sku)}</code>` },
        { label: 'Producto', render: (r) => `<b>${esc(r.name)}</b><div class="small muted">${esc(r.category)}</div>` },
        { label: 'Stock', cls: 'num', render: (r) => `${r.stock} ${esc(r.unit)} ${r.is_low ? '<span class="badge badge--warn">Bajo</span>' : ''}` },
        { label: 'Mínimo', cls: 'num', render: (r) => r.min_stock },
        ...(manage ? [{ label: 'Costo unit.', cls: 'num', render: (r) => money(r.unit_cost) }] : []),
        { label: 'Vence', render: (r) => r.expiry_date ? `${fmtDate(r.expiry_date)} ${r.expiring ? '<span class="badge badge--bad">Pronto</span>' : ''}` : '—' },
        { label: '', cls: 'actions', render: (r) => `
          ${consume || manage ? `<button class="btn btn--ghost btn--sm" data-move="${r.id}">Movimiento</button>` : ''}
          ${manage ? `<button class="btn btn--ghost btn--sm" data-edit="${r.id}">Editar</button>` : ''}` },
      ], 'Sin productos')}
    </div>`;

  const refresh = () => render(el, session, f);
  el.querySelector('#i-filter').addEventListener('submit', (e) => {
    e.preventDefault();
    render(el, session, { q: e.target.q.value, low: e.target.low.checked ? '1' : '' });
  });
  el.querySelector('#i-new')?.addEventListener('click', () => productForm(null, refresh));
  el.querySelector('#i-kardex').addEventListener('click', () => kardex());
  const byId = (id) => rows.find((r) => r.id === Number(id));
  el.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () => productForm(byId(b.dataset.edit), refresh)));
  el.querySelectorAll('[data-move]').forEach((b) => b.addEventListener('click', () => moveForm(byId(b.dataset.move), manage, refresh)));
}

function productForm(p, onSaved) {
  modal({
    title: p ? 'Editar producto' : 'Nuevo producto',
    body: `<form class="form-grid" novalidate>
      <label>SKU <input name="sku" required value="${esc(p?.sku || '')}" ${p ? 'disabled' : ''} /></label>
      <label>Nombre <input name="name" required value="${esc(p?.name || '')}" /></label>
      <label>Categoría <input name="category" value="${esc(p?.category || 'Insumos')}" list="cats" />
        <datalist id="cats"><option>Inyectables</option><option>Insumos</option><option>Dermocosmética</option><option>Equipos</option></datalist></label>
      <label>Unidad <input name="unit" value="${esc(p?.unit || 'unidad')}" /></label>
      ${p ? '' : '<label>Stock inicial <input type="number" min="0" step="any" name="stock" value="0" /></label>'}
      <label>Stock mínimo (alerta) <input type="number" min="0" step="any" name="min_stock" value="${p?.min_stock ?? 0}" /></label>
      <label>Costo unitario (S/) <input type="number" min="0" step="0.01" name="unit_cost" value="${p?.unit_cost ?? 0}" /></label>
      <label>Vencimiento <input type="date" name="expiry_date" value="${esc(p?.expiry_date || '')}" /></label>
      <div class="form-msg full"></div>
      <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
      <button class="btn btn--primary" type="submit">Guardar</button></div></form>`,
    onMount(root, close) {
      bindForm(root.querySelector('form'), async (d) => {
        if (p) await api.patch(`/products/${p.id}`, d); else await api.post('/products', d);
        close(); toast('Producto guardado', 'ok'); onSaved();
      });
    },
  });
}

function moveForm(p, manage, onSaved) {
  modal({
    title: `Movimiento · ${p.name}`,
    body: `<p class="muted">Stock actual: <b>${p.stock} ${esc(p.unit)}</b></p>
      <form class="form-grid" novalidate>
        <label>Tipo <select name="type">
          <option value="salida">Salida (consumo / uso en tratamiento)</option>
          ${manage ? '<option value="entrada">Entrada (compra / reposición)</option><option value="ajuste">Ajuste (conteo físico: fija el stock)</option>' : ''}
        </select></label>
        <label>Cantidad <input type="number" name="quantity" min="0" step="any" required /></label>
        <label class="full">Motivo <input name="reason" required placeholder="Ej.: Uso en cita de Valeria H." /></label>
        <div class="form-msg full"></div>
        <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
        <button class="btn btn--primary" type="submit">Registrar</button></div></form>`,
    onMount(root, close) {
      bindForm(root.querySelector('form'), async (d) => {
        const r = await api.post(`/products/${p.id}/movements`, d);
        close();
        toast(`Stock actualizado: ${r.stock} ${r.unit}`, 'ok');
        if (r.lowStock) toast(`⚠ ${r.name} está por debajo del stock mínimo`, 'bad');
        onSaved();
      });
    },
  });
}

async function kardex() {
  const rows = await api.get('/products/movements');
  const badge = { entrada: 'badge--ok', salida: 'badge--blush', ajuste: 'badge--warn' };
  modal({
    title: 'Kardex · últimos movimientos', wide: true,
    body: table(rows, [
      { label: 'Fecha', render: (r) => fmtDateTime(r.created_at) },
      { label: 'Producto', render: (r) => esc(r.product_name) },
      { label: 'Tipo', render: (r) => `<span class="badge ${badge[r.type]}">${r.type}</span>` },
      { label: 'Cant.', cls: 'num', render: (r) => r.quantity },
      { label: 'Stock final', cls: 'num', render: (r) => r.stock_after },
      { label: 'Usuario', render: (r) => esc(r.user_name) },
      { label: 'Motivo', render: (r) => esc(r.reason || '') },
    ]),
  });
}
