/**
 * @file views/users.js
 * @description Gestión de usuarios (Gerente / Administrador).
 *  - El gerente puede asignar o cambiar el rol de CUALQUIER usuario (nuevo o antiguo), incluso otros gerentes.
 *  - El administrador gestiona a todos menos a los gerentes.
 *  - DNI con autocompletado del nombre y opción de DNI aleatorio.
 *  - Aviso claro si el usuario, correo o DNI ya existen (perfil duplicado).
 *  - Mensaje de bienvenida al crear la cuenta.
 */
import { api } from '../api.js';
import { esc, table, modal, bindForm, toast, confirmDialog, fmtDateTime } from '../ui.js';
import { dniButtons, wireDni } from '../dni.js';

export async function render(el, session, q = '') {
  const [rows, roles] = await Promise.all([api.get('/users', { q }), api.get('/users/roles')]);
  const manageable = new Set(roles.map((r) => r.code));
  const me = session.user;

  el.innerHTML = `
    <div class="card">
      <div class="toolbar">
        <form id="u-search" class="row"><input name="q" placeholder="Buscar por nombre o usuario" value="${esc(q)}" />
          <button class="btn btn--ghost">Buscar</button></form>
        <div class="spacer"></div>
        <button class="btn btn--primary" id="u-new">+ Nuevo usuario</button>
      </div>
      <p class="small muted">Como <b>${esc(me.role_label)}</b> puedes asignar los roles: ${roles.map((r) => esc(r.label)).join(', ') || 'ninguno'}.
        Cambia el rol de cualquier usuario directamente en la columna <b>Rol</b>.</p>
    </div>
    <div class="card">
      ${table(rows, [
        { label: 'Nombre', render: (r) => `<b>${esc(r.full_name)}</b><div class="small muted">@${esc(r.username)} · ${esc(r.email)}${r.dni ? ` · DNI ${esc(r.dni)}` : ''}</div>` },
        { label: 'Rol', render: (r) => manageable.has(r.role) && r.id !== me.id
          ? `<select class="role-select" data-role="${r.id}" aria-label="Rol de ${esc(r.full_name)}">${roles.map((x) =>
              `<option value="${x.code}" ${x.code === r.role ? 'selected' : ''}>${esc(x.label)}</option>`).join('')}</select>`
          : `<span class="badge">${esc(r.role_label)}</span>${r.id === me.id ? ' <span class="small muted">(tú)</span>' : ''}` },
        { label: 'Jornada', cls: 'num', render: (r) => `${r.shift_hours} h` },
        { label: 'Estado', render: (r) => !r.active ? '<span class="badge badge--muted">Inactivo</span>'
          : r.locked_at ? '<span class="badge badge--bad">Bloqueado</span>'
          : r.must_change_password ? '<span class="badge badge--warn">Clave temporal</span>'
          : '<span class="badge badge--ok">Activo</span>' },
        { label: 'Último acceso', render: (r) => fmtDateTime(r.last_login_at) },
        { label: '', cls: 'actions', render: (r) => manageable.has(r.role) && r.id !== me.id ? `
          ${r.locked_at ? `<button class="btn btn--ghost btn--sm" data-unlock="${r.id}">Desbloquear</button>` : ''}
          <button class="btn btn--ghost btn--sm" data-edit="${r.id}">Editar</button>
          ${r.active ? `<button class="btn btn--danger btn--sm" data-del="${r.id}">Quitar</button>`
            : `<button class="btn btn--ghost btn--sm" data-activate="${r.id}">Reactivar</button>`}`
          : '<span class="small muted">—</span>' },
      ])}
    </div>`;

  const refresh = () => render(el, session, q);
  const byId = (id) => rows.find((r) => r.id === Number(id));
  el.querySelector('#u-search').addEventListener('submit', (e) => { e.preventDefault(); render(el, session, e.target.q.value); });
  el.querySelector('#u-new').addEventListener('click', () => userForm(null, roles, refresh));
  el.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () => userForm(byId(b.dataset.edit), roles, refresh)));

  const act = async (id, body, msg) => {
    try { await api.patch(`/users/${id}`, body); toast(msg, 'ok'); refresh(); } catch (e) { toast(e.message, 'bad'); }
  };
  // Cambio de rol en un clic (usuarios nuevos o antiguos)
  el.querySelectorAll('[data-role]').forEach((sel) => sel.addEventListener('change', async () => {
    const u = byId(sel.dataset.role);
    const label = sel.options[sel.selectedIndex].text;
    if (!(await confirmDialog(`¿Cambiar el rol de ${u.full_name} de «${u.role_label}» a «${label}»? Sus permisos cambiarán en su próximo acceso.`, 'Cambiar rol'))) {
      sel.value = u.role; return;
    }
    try { await api.patch(`/users/${u.id}`, { role: sel.value }); toast(`Rol actualizado: ${u.full_name} ahora es ${label}`, 'ok'); refresh(); } catch (e) { sel.value = u.role; toast(e.message, 'bad'); }
  }));
  el.querySelectorAll('[data-unlock]').forEach((b) => b.addEventListener('click', () => act(b.dataset.unlock, { unlock: true }, 'Cuenta desbloqueada')));
  el.querySelectorAll('[data-activate]').forEach((b) => b.addEventListener('click', () => act(b.dataset.activate, { active: true }, 'Usuario reactivado')));
  el.querySelectorAll('[data-del]').forEach((b) => b.addEventListener('click', async () => {
    const u = byId(b.dataset.del);
    if (!(await confirmDialog(`¿Quitar el acceso de ${u.full_name}? Se conservará su historial.`, 'Quitar acceso'))) return;
    try { await api.del(`/users/${u.id}`); toast('Usuario desactivado', 'ok'); refresh(); } catch (e) { toast(e.message, 'bad'); }
  }));
}

function userForm(u, roles, onSaved) {
  modal({
    title: u ? `Editar · ${u.full_name}` : 'Nuevo usuario',
    body: `<form class="form-grid" novalidate>
      <label>DNI <span class="row nowrap"><input name="dni" maxlength="8" value="${esc(u?.dni || '')}" placeholder="8 dígitos: se completa el nombre" autocomplete="off" />${dniButtons(true)}</span></label>
      <label>Nombre completo <input name="full_name" required value="${esc(u?.full_name || '')}" /></label>
      <label>Usuario <input name="username" required value="${esc(u?.username || '')}" ${u ? 'disabled' : ''} autocomplete="off" /></label>
      <label>Correo (para recuperar contraseña) <input type="email" name="email" required value="${esc(u?.email || '')}" /></label>
      <label>Rol <select name="role">${roles.map((r) => `<option value="${r.code}" ${u?.role === r.code ? 'selected' : ''}>${esc(r.label)}</option>`).join('')}</select></label>
      <label class="full" data-specialty ${u?.role === 'medico' ? '' : 'hidden'}>Especialidad (se muestra en la página web) <input name="specialty" maxlength="80" value="${esc(u?.specialty || '')}" /></label>
      <label>Jornada diaria (horas) <input type="number" name="shift_hours" min="1" max="24" step="0.5" value="${u?.shift_hours ?? 8}" /></label>
      <label class="full">${u ? 'Nueva contraseña temporal (opcional)' : 'Contraseña temporal'}
        <input type="text" name="password" ${u ? '' : 'required'} autocomplete="new-password" placeholder="Mín. 8, mayúscula, minúscula y número" /></label>
      <p class="small muted full">El usuario deberá cambiar la contraseña temporal en su primer ingreso.</p>
      <div class="form-msg full"></div>
      <div class="modal__foot full"><button type="button" class="btn btn--ghost" data-close>Cancelar</button>
      <button class="btn btn--primary" type="submit">Guardar</button></div></form>`,
    onMount(root, close) {
      const form = root.querySelector('form');
      wireDni(form);
      form.role.addEventListener('change', () => { root.querySelector('[data-specialty]').hidden = form.role.value !== 'medico'; });
      bindForm(form, async (d) => {
        if (!d.password) delete d.password;
        if (!d.dni) { if (u?.dni) d.dni = ''; else delete d.dni; }
        if (u) {
          await api.patch(`/users/${u.id}`, d);
          close(); toast('Usuario guardado', 'ok'); onSaved();
        } else {
          const created = await api.post('/users', d);
          close(); onSaved(); welcome(created);
        }
      });
    },
  });
}

/** Mensaje de bienvenida inmediatamente después de registrar al usuario. */
function welcome(u) {
  modal({
    title: '¡Usuario registrado!',
    body: `<div class="welcome">
      <div class="welcome__icon" aria-hidden="true">🎉</div>
      <h3>Bienvenido/a al equipo, ${esc(u.full_name.split(' ')[0])}</h3>
      <p>La cuenta <b>@${esc(u.username)}</b> (${esc(u.role_label)}) ya está activa.</p>
      <ul class="checklist">
        <li>Se envió un mensaje de bienvenida a <b>${esc(u.email)}</b> con los pasos para ingresar.</li>
        <li>Entrégale su contraseña temporal en persona: el sistema le pedirá cambiarla en su primer ingreso.</li>
        <li>Puedes cambiar su rol en cualquier momento desde la columna <b>Rol</b>.</li>
      </ul>
      <p class="small muted">Revisa el estado del envío en <a href="#/notificaciones">Notificaciones</a>.</p>
      <div class="modal__foot"><button class="btn btn--primary" data-close>Entendido</button></div></div>`,
  });
}
