/**
 * @file js/auth.js
 * @description Pantallas de acceso: login (bloqueo al 4.º intento fallido + código de recuperación
 * automático al correo), recuperación (código por correo o permiso del gerente), restablecimiento
 * y cambio de contraseña.
 */
import { api } from './api.js';
import { $, esc, modal, bindForm, toast } from './ui.js';

const PWD_HINT = 'Mínimo 8 caracteres, con mayúscula, minúscula y número.';

/**
 * Diálogo de recuperación.
 * @param {{locked?:boolean, identifier?:string, message?:string}} opts
 */
export function openRecovery({ locked = false, identifier = '', message = '' } = {}) {
  modal({
    title: locked ? 'Cuenta bloqueada' : 'Recuperar contraseña',
    body: `
      ${locked ? `<div class="alert alert--bad">${esc(message || 'Llegaste al 4.º intento fallido: tu cuenta se bloqueó.')}</div>` : ''}
      <p class="muted">Elige cómo quieres recuperar el acceso:</p>
      <div class="tabs" role="tablist">
        <button type="button" class="active" data-tab="email">📧 Por correo</button>
        <button type="button" data-tab="gerente">🛡️ Permiso del gerente</button>
      </div>
      <form id="recovery-form" class="grid mt" novalidate>
        <input type="hidden" name="method" value="email" />
        <label>Usuario o correo registrado
          <input name="identifier" required value="${esc(identifier)}" autocomplete="username" />
        </label>
        <label data-only="gerente" hidden>Motivo (opcional)
          <textarea name="reason" maxlength="300" placeholder="Ej.: olvidé mi contraseña después de vacaciones"></textarea>
        </label>
        <p class="small muted" data-help>Te enviaremos un código de 6 dígitos al correo con el que te registraste. Vence en 15 minutos.</p>
        <div class="form-msg" role="alert"></div>
        <div class="modal__foot">
          <button type="button" class="btn btn--ghost" data-close>Cancelar</button>
          <button type="submit" class="btn btn--primary">Enviar</button>
        </div>
      </form>`,
    onMount(root, close) {
      const form = $('#recovery-form', root);
      root.querySelectorAll('[data-tab]').forEach((b) => b.addEventListener('click', () => {
        root.querySelectorAll('[data-tab]').forEach((x) => x.classList.toggle('active', x === b));
        const m = b.dataset.tab;
        form.method.value = m;
        $('[data-only="gerente"]', root).hidden = m !== 'gerente';
        $('[data-help]', root).textContent = m === 'email'
          ? 'Te enviaremos un código de 6 dígitos al correo con el que te registraste. Vence en 15 minutos.'
          : 'El gerente recibirá tu solicitud y te entregará una contraseña temporal en persona.';
      }));
      bindForm(form, async (data) => {
        const r = await api.post('/auth/recover', data);
        close();
        if (data.method === 'email') {                     // el código llega al correo: se ingresa aquí mismo
          openCodeReset({ identifier: data.identifier, message: r.message });
          return;
        }
        modal({ title: 'Solicitud registrada', body: `<div class="alert alert--ok">${esc(r.message)}</div>
          <div class="modal__foot"><button class="btn btn--primary" data-close>Entendido</button></div>` });
      });
    },
  });
}

/**
 * Ingreso del código de 6 dígitos que llegó al correo + nueva contraseña (desbloquea la cuenta).
 * @param {{identifier:string, sentTo?:string, message?:string, locked?:boolean}} opts
 */
export function openCodeReset({ identifier = '', sentTo = '', message = '', locked = false } = {}) {
  modal({
    title: locked ? 'Cuenta bloqueada' : 'Ingresa tu código',
    sticky: true,
    body: `
      <div class="alert ${locked ? 'alert--bad' : 'alert--ok'}">${esc(message || 'Te enviamos un código de 6 dígitos a tu correo.')}</div>
      <form class="grid code-form" novalidate>
        <input type="hidden" name="identifier" value="${esc(identifier)}" />
        <label>Código de 6 dígitos${sentTo ? ` <span class="small muted">(enviado a ${esc(sentTo)})</span>` : ''}
          <input name="code" class="code-input" inputmode="numeric" autocomplete="one-time-code" maxlength="6" pattern="\\d{6}"
                 placeholder="••••••" required />
        </label>
        <label>Nueva contraseña <input name="newPassword" type="password" required autocomplete="new-password" /></label>
        <label>Repetir nueva contraseña <input name="confirm" type="password" required autocomplete="new-password" /></label>
        <p class="small muted">${PWD_HINT} Revisa también la carpeta de spam. El código vence en 15 minutos.</p>
        <div class="form-msg" role="alert"></div>
        <div class="modal__foot code-foot">
          <button type="button" class="btn btn--ghost btn--sm" data-resend>↻ Reenviar código</button>
          <button type="button" class="btn btn--ghost btn--sm" data-manager>🛡️ Pedir permiso al gerente</button>
          <span class="spacer"></span>
          <button type="button" class="btn btn--ghost" data-close>Cancelar</button>
          <button type="submit" class="btn btn--primary">Cambiar contraseña</button>
        </div>
      </form>`,
    onMount(root, close) {
      const form = root.querySelector('form');
      const msg = form.querySelector('.form-msg');
      const resend = form.querySelector('[data-resend]');
      form.code.addEventListener('input', () => { form.code.value = form.code.value.replace(/\D/g, '').slice(0, 6); });
      setTimeout(() => form.code.focus(), 50);
      let timer;
      const cooldown = (s = 60) => {
        clearInterval(timer);
        resend.disabled = true;
        timer = setInterval(() => {
          s -= 1; resend.textContent = `↻ Reenviar código (${s} s)`;
          if (s <= 0) { clearInterval(timer); resend.disabled = false; resend.textContent = '↻ Reenviar código'; }
        }, 1000);
      };
      cooldown();
      resend.addEventListener('click', async () => {
        try {
          const r = await api.post('/auth/recover', { method: 'email', identifier });
          msg.className = 'form-msg ok'; msg.textContent = r.message; cooldown();
        } catch (e) { msg.className = 'form-msg'; msg.textContent = e.message; }
      });
      form.querySelector('[data-manager]').addEventListener('click', () => { close(); openRecovery({ identifier }); });
      form.addEventListener('submit', async (e) => {
        e.preventDefault();
        msg.className = 'form-msg'; msg.textContent = '';
        if (!/^\d{6}$/.test(form.code.value)) { msg.textContent = 'Escribe los 6 dígitos del código.'; form.code.focus(); return; }
        if (form.newPassword.value !== form.confirm.value) { msg.textContent = 'Las contraseñas no coinciden'; return; }
        const btn = form.querySelector('[type=submit]');
        btn.disabled = true;
        try {
          const r = await api.post('/auth/reset-code', { identifier, code: form.code.value, newPassword: form.newPassword.value });
          clearInterval(timer); close();
          modal({ title: 'Contraseña actualizada', body: `<div class="alert alert--ok">✅ ${esc(r.message)}</div>
            <div class="modal__foot"><button class="btn btn--primary" data-close>Iniciar sesión</button></div>` });
          const login = document.querySelector('#login-form');
          if (login) { login.username.value = identifier; login.password.value = ''; }
        } catch (err) {
          msg.textContent = err.message;
          if (err.code === 'CODE_INVALID') { form.code.select(); }
        } finally { btn.disabled = false; }
      });
    },
  });
}

/** Configura el formulario de login. `onSuccess(user)` se llama al entrar. */
export function setupLogin(onSuccess) {
  const form = $('#login-form');
  const msg = $('#login-msg');

  // Mostrar/ocultar contraseña
  form.querySelector('[data-action="toggle-pwd"]').addEventListener('click', () => {
    const i = form.password; i.type = i.type === 'password' ? 'text' : 'password';
  });
  form.querySelector('[data-action="open-recovery"]').addEventListener('click',
    () => openRecovery({ identifier: form.username.value }));

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    msg.textContent = '';
    const btn = form.querySelector('[type=submit]');
    btn.disabled = true;
    try {
      const { token, user } = await api.post('/auth/login', { username: form.username.value, password: form.password.value });
      api.token = token;
      form.reset();
      onSuccess(user);
    } catch (err) {
      if (err.code === 'ACCOUNT_LOCKED') {
        // ← Requisito: al 4.º intento fallido se bloquea y llega un código de recuperación al correo.
        msg.textContent = 'Cuenta bloqueada: revisa tu correo.';
        openCodeReset({ locked: true, identifier: form.username.value, sentTo: err.data.codeSentTo, message: err.message });
      } else {
        msg.textContent = err.message;
      }
      form.password.value = '';
      form.password.focus();
    } finally { btn.disabled = false; }
  });
}

/** Formulario de restablecimiento con el token del enlace del correo. */
export function setupReset(token, goLogin) {
  const form = $('#reset-form');
  const msg = $('#reset-msg');
  form.onsubmit = async (e) => {
    e.preventDefault();
    msg.className = 'form-msg'; msg.textContent = '';
    if (form.newPassword.value !== form.confirm.value) { msg.textContent = 'Las contraseñas no coinciden'; return; }
    try {
      const r = await api.post('/auth/reset', { token, newPassword: form.newPassword.value });
      msg.className = 'form-msg ok'; msg.textContent = r.message;
      form.reset();
      setTimeout(goLogin, 1800);
    } catch (err) { msg.textContent = err.message; }
  };
}

/**
 * Cambio de contraseña. Si `forced` es true (contraseña temporal) el modal
 * no se puede cerrar hasta completarlo.
 */
export function openChangePassword({ forced = false, onDone } = {}) {
  modal({
    title: forced ? 'Crea tu nueva contraseña' : 'Cambiar contraseña',
    closable: !forced,
    body: `
      ${forced ? '<div class="alert">Estás usando una contraseña temporal. Por seguridad debes cambiarla para continuar.</div>' : ''}
      <form class="grid" novalidate>
        <label>Contraseña actual <input name="currentPassword" type="password" required autocomplete="current-password" /></label>
        <label>Nueva contraseña <input name="newPassword" type="password" required autocomplete="new-password" /></label>
        <label>Repetir nueva contraseña <input name="confirm" type="password" required autocomplete="new-password" /></label>
        <p class="small muted">${PWD_HINT}</p>
        <div class="form-msg" role="alert"></div>
        <div class="modal__foot">
          ${forced ? '' : '<button type="button" class="btn btn--ghost" data-close>Cancelar</button>'}
          <button type="submit" class="btn btn--primary">Guardar</button>
        </div>
      </form>`,
    onMount(root, close) {
      bindForm(root.querySelector('form'), async (d) => {
        if (d.newPassword !== d.confirm) throw new Error('Las contraseñas no coinciden');
        await api.post('/auth/change-password', d);
        close();
        toast('Contraseña actualizada', 'ok');
        onDone?.();
      });
    },
  });
}
