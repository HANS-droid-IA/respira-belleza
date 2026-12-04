/**
 * @file views/sales.js
 * @description Módulo comercial (fusión EstéticaPlus):
 *   - `renderPos`:     punto de venta (buscar productos, carrito, cliente, registrar).
 *   - `renderHistory`: historial de ventas con verificación, anulación y comprobantes.
 *
 * Seguridad: el navegador SOLO envía {product_id, quantity}. El precio y el total
 * se calculan en el servidor con los valores de "AHOMproducto" (no manipulables).
 */
import { api } from '../api.js';
import { esc, table, modal, toast, money, fmtDateTime, todayLocal, confirmDialog } from '../ui.js';

const SALE_BADGE = { registrada: 'badge', verificada: 'badge badge--ok', anulada: 'badge badge--bad' };
const SALE_LABEL = { registrada: 'Registrada', verificada: 'Verificada', anulada: 'Anulada' };

/* ════════════════════════════ Punto de venta ════════════════════════════ */

/** Carrito en memoria del módulo (sobrevive al refresco de la lista de productos). */
const cart = new Map();   // product_id → { p, qty }

export async function renderPos(el, session) {
  el.innerHTML = `
    <div class="pos">
      <div class="card pos__catalog">
        <form class="toolbar" id="pos-search">
          <input name="q" placeholder="Buscar producto, SKU o categoría" autocomplete="off" />
          <button class="btn btn--ghost">Buscar</button>
          <div class="spacer"></div>
          <span class="small muted" id="pos-count"></span>
        </form>
        <div id="pos-products" class="pos__list"><div class="muted">Cargando…</div></div>
      </div>
      <div class="card pos__cart">
        <div class="card__head"><h3>🧾 Venta actual</h3><button class="link-btn" id="pos-clear">Vaciar</button></div>
        <label class="pos__client">Cliente (opcional)
          <input id="pos-patient" list="pos-pats" placeholder="Nombre o DNI · vacío = Cliente general" autocomplete="off" />
          <datalist id="pos-pats"></datalist>
        </label>
        <div id="pos-lines"></div>
        <div class="pos__total"><span>Total estimado</span><b id="pos-total">S/ 0.00</b></div>
        <p class="small muted">El total definitivo lo calcula el servidor con el precio vigente.</p>
        <button class="btn btn--primary btn--block btn--xl" id="pos-pay" disabled>Registrar venta</button>
      </div>
    </div>`;

  let products = [];
  let patients = [];
  const load = async (q = '') => {
    products = await api.get('/sales/products', { q });
    el.querySelector('#pos-count').textContent = `${products.length} producto(s) vendibles`;
    el.querySelector('#pos-products').innerHTML = products.length ? products.map((p) => `
      <button type="button" class="pos__item" data-add="${p.id}" ${p.stock <= 0 ? 'disabled' : ''}>
        <span class="pos__name">${esc(p.name)}</span>
        <span class="small muted">${esc(p.sku)} · ${esc(p.category)}</span>
        <span class="pos__meta"><b>${money(p.sale_price)}</b>
          <span class="badge ${p.stock <= 5 ? 'badge--warn' : 'badge--muted'}">Stock ${p.stock}</span></span>
      </button>`).join('') : '<div class="empty">Sin productos para esa búsqueda</div>';
  };

  const renderCart = () => {
    const lines = [...cart.values()];
    el.querySelector('#pos-lines').innerHTML = lines.length ? lines.map(({ p, qty }) => `
      <div class="pos__line">
        <div><b>${esc(p.name)}</b><div class="small muted">${money(p.sale_price)} c/u</div></div>
        <div class="pos__qty">
          <button class="icon-btn" data-dec="${p.id}" aria-label="Quitar uno">−</button>
          <span>${qty}</span>
          <button class="icon-btn" data-inc="${p.id}" aria-label="Agregar uno">+</button>
        </div>
        <b class="num">${money(p.sale_price * qty)}</b>
      </div>`).join('') : '<div class="empty">Agrega productos desde la lista</div>';
    const total = lines.reduce((s, { p, qty }) => s + p.sale_price * qty, 0);
    el.querySelector('#pos-total').textContent = money(total);
    el.querySelector('#pos-pay').disabled = !lines.length;
  };

  const add = (p, delta) => {
    const cur = cart.get(p.id)?.qty || 0;
    const next = cur + delta;
    if (next > p.stock) return toast(`Solo hay ${p.stock} en stock de ${p.name}`, 'bad');
    if (next <= 0) cart.delete(p.id); else cart.set(p.id, { p, qty: next });
    renderCart();
  };

  el.querySelector('#pos-search').addEventListener('submit', (e) => { e.preventDefault(); load(e.target.q.value); });
  el.querySelector('#pos-products').addEventListener('click', (e) => {
    const b = e.target.closest('[data-add]');
    if (b) add(products.find((x) => x.id === Number(b.dataset.add)), 1);
  });
  el.querySelector('#pos-lines').addEventListener('click', (e) => {
    const b = e.target.closest('[data-inc],[data-dec]');
    if (!b) return;
    const id = Number(b.dataset.inc || b.dataset.dec);
    add(cart.get(id).p, b.dataset.inc ? 1 : -1);
  });
  el.querySelector('#pos-clear').addEventListener('click', () => { cart.clear(); renderCart(); });

  el.querySelector('#pos-pay').addEventListener('click', async (e) => {
    const txt = el.querySelector('#pos-patient').value.trim();
    let patient_id = null;
    if (txt) {
      const dni = txt.split('·').pop().trim();
      const found = patients.find((p) => p.dni === dni || p.full_name.toLowerCase() === txt.toLowerCase());
      if (!found) return toast('Cliente no encontrado. Elíjalo de la lista o deje el campo vacío.', 'bad');
      patient_id = found.id;
    }
    e.target.disabled = true;
    try {
      const sale = await api.post('/sales', {
        patient_id, items: [...cart.values()].map(({ p, qty }) => ({ product_id: p.id, quantity: qty })),
      });
      cart.clear();
      el.querySelector('#pos-patient').value = '';
      renderCart();
      toast(`Venta ${sale.code} registrada · ${money(sale.total)}`, 'ok');
      openReceipt(sale);
      load(el.querySelector('#pos-search').q.value);
    } catch (err) {
      toast(err.message, 'bad');
      e.target.disabled = false;
    }
  });

  renderCart();
  await load();
  if (session.can('patients:view')) {
    patients = await api.get('/patients');
    el.querySelector('#pos-pats').innerHTML = patients.map((p) =>
      `<option value="${esc(p.full_name)} · ${esc(p.dni)}"></option>`).join('');
  }
}

/* ════════════════════════════ Historial ════════════════════════════ */

export async function renderHistory(el, session, f = { from: '', to: '', status: '', q: '' }) {
  const manage = session.can('sales:manage');
  const filters = { from: f.from || shiftDays(todayLocal(), -30), to: f.to || todayLocal(), status: f.status, q: f.q };
  const rows = await api.get('/sales', filters);
  const valid = rows.filter((r) => r.status !== 'anulada');
  const total = valid.reduce((s, r) => s + r.total, 0);
  const pending = rows.filter((r) => r.status === 'registrada').length;

  el.innerHTML = `
    <div class="grid grid--stats">
      <div class="card stat"><div class="stat__label">${manage ? 'Ventas del periodo' : 'Mis ventas del periodo'}</div><div class="stat__value">${valid.length}</div></div>
      <div class="card stat"><div class="stat__label">Total vendido</div><div class="stat__value">${money(total)}</div></div>
      <div class="card stat ${pending ? 'stat--warn' : ''}"><div class="stat__label">Por verificar</div><div class="stat__value">${pending}</div></div>
    </div>
    <div class="card">
      <form class="toolbar" id="s-filter">
        <label>Desde <input type="date" name="from" value="${esc(filters.from)}" /></label>
        <label>Hasta <input type="date" name="to" value="${esc(filters.to)}" /></label>
        <label>Estado <select name="status">
          <option value="">Todos</option>
          ${Object.entries(SALE_LABEL).map(([k, v]) => `<option value="${k}" ${f.status === k ? 'selected' : ''}>${v}</option>`).join('')}
        </select></label>
        <input name="q" placeholder="Código, cliente, DNI o vendedor" value="${esc(f.q || '')}" />
        <button class="btn btn--ghost">Filtrar</button>
        <div class="spacer"></div>
        ${session.can('sales:create') ? '<a class="btn btn--primary" href="#/punto-venta">+ Nueva venta</a>' : ''}
      </form>
    </div>
    <div class="card">
      ${table(rows, [
        { label: 'Código', render: (r) => `<code>${esc(r.code)}</code>` },
        { label: 'Fecha', render: (r) => fmtDateTime(r.sold_at) },
        { label: 'Cliente', render: (r) => r.patient_name ? `${esc(r.patient_name)}<div class="small muted">${esc(r.patient_dni)}</div>` : '<span class="muted">Cliente general</span>' },
        ...(manage ? [{ label: 'Vendedor', render: (r) => esc(r.seller_name) }] : []),
        { label: 'Ítems', cls: 'num', render: (r) => r.items_count },
        { label: 'Total', cls: 'num', render: (r) => `<b>${money(r.total)}</b>` },
        { label: 'Estado', render: (r) => `<span class="${SALE_BADGE[r.status]}">${SALE_LABEL[r.status]}</span>` },
        { label: '', cls: 'actions', render: (r) => `
          <button class="btn btn--ghost btn--sm" data-view="${r.id}">Comprobante</button>
          ${manage && r.status === 'registrada' ? `<button class="btn btn--ghost btn--sm" data-verify="${r.id}">Verificar</button>` : ''}
          ${manage && r.status !== 'anulada' ? `<button class="btn btn--danger btn--sm" data-void="${r.id}">Anular</button>` : ''}` },
      ], 'No hay ventas en el periodo')}
    </div>`;

  const refresh = () => renderHistory(el, session, f);
  el.querySelector('#s-filter').addEventListener('submit', (e) => {
    e.preventDefault();
    const d = Object.fromEntries(new FormData(e.target).entries());
    renderHistory(el, session, d);
  });
  el.querySelectorAll('[data-view]').forEach((b) => b.addEventListener('click', async () =>
    openReceipt(await api.get(`/sales/${b.dataset.view}`))));
  el.querySelectorAll('[data-verify]').forEach((b) => b.addEventListener('click', async () => {
    if (!await confirmDialog('¿Marcar la venta como verificada (caja conforme)?', 'Verificar')) return;
    try { await api.post(`/sales/${b.dataset.verify}/verify`); toast('Venta verificada', 'ok'); refresh(); } catch (err) { toast(err.message, 'bad'); }
  }));
  el.querySelectorAll('[data-void]').forEach((b) => b.addEventListener('click', () => voidForm(rows.find((r) => r.id === Number(b.dataset.void)), refresh)));
}

function voidForm(sale, onDone) {
  modal({
    title: `Anular venta ${sale.code}`,
    body: `<p>Se reingresará al inventario el stock de cada producto. Esta acción queda en la auditoría.</p>
      <form class="form-grid" novalidate>
        <label class="full">Motivo <input name="reason" required minlength="5" maxlength="255" placeholder="Ej.: Cliente devolvió el producto" /></label>
        <div class="form-msg full"></div>
        <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
        <button class="btn btn--danger" type="submit">Anular venta</button></div></form>`,
    onMount(root, close) {
      root.querySelector('form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const msg = root.querySelector('.form-msg');
        try {
          await api.post(`/sales/${sale.id}/void`, { reason: e.target.reason.value });
          close(); toast('Venta anulada y stock reingresado', 'ok'); onDone();
        } catch (err) { msg.textContent = err.message; }
      });
    },
  });
}

/** Comprobante: vista previa en texto + descargas (TXT / HTML) generadas en el servidor. */
async function openReceipt(sale) {
  let text = '';
  try {
    text = await fetchText(`/sales/${sale.id}/receipt?format=TEXTO`);
  } catch (err) { return toast(err.message, 'bad'); }
  modal({
    title: `Comprobante ${sale.code}`,
    body: `<pre class="receipt">${esc(text)}</pre>
      <div class="modal__foot">
        <button class="btn btn--ghost" data-dl="TEXTO">Descargar .txt</button>
        <button class="btn btn--primary" data-dl="HTML">Descargar .html</button></div>`,
    onMount(root) {
      root.querySelectorAll('[data-dl]').forEach((b) => b.addEventListener('click', () =>
        api.download(`/sales/${sale.id}/receipt?format=${b.dataset.dl}`, `${sale.code}.${b.dataset.dl === 'HTML' ? 'html' : 'txt'}`)
          .catch((err) => toast(err.message, 'bad'))));
    },
  });
}

async function fetchText(url) {
  const res = await fetch(`/api${url}`, { headers: { Authorization: `Bearer ${api.token}` } });
  if (!res.ok) throw new Error((await res.json().catch(() => ({}))).error?.message || 'No se pudo obtener el comprobante');
  return res.text();
}

const shiftDays = (ymd, n) => {
  const d = new Date(`${ymd}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
};
