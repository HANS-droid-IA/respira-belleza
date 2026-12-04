/**
 * @file js/api.js
 * @description Cliente HTTP de la API.
 *
 * Patrón: **Facade + Singleton** — un único punto para hablar con el backend.
 * Gestiona el token (sessionStorage: se borra al cerrar la pestaña), el formato
 * de errores y la expiración de sesión.
 */

const TOKEN_KEY = 'rb_token';

/** Error tipado con el `code` que envía el servidor. */
export class ApiError extends Error {
  constructor(status, body) {
    super(body?.error?.message || 'Error de conexión');
    this.status = status;
    this.code = body?.error?.code;
    this.data = body?.error || {};
  }
}

class ApiClient {
  #onUnauthorized = () => {};

  get token() { return sessionStorage.getItem(TOKEN_KEY); }
  set token(t) { t ? sessionStorage.setItem(TOKEN_KEY, t) : sessionStorage.removeItem(TOKEN_KEY); }

  /** Callback cuando la sesión caduca (lo registra la app). */
  onUnauthorized(fn) { this.#onUnauthorized = fn; }

  /**
   * Petición genérica.
   * @param {string} method
   * @param {string} url      Ruta relativa a /api
   * @param {object|FormData} [body]
   */
  async request(method, url, body) {
    const headers = {};
    if (this.token) headers.Authorization = `Bearer ${this.token}`;
    const isForm = body instanceof FormData;
    if (body && !isForm) headers['Content-Type'] = 'application/json';

    let res;
    try {
      res = await fetch(`/api${url}`, { method, headers, body: isForm ? body : body ? JSON.stringify(body) : undefined });
    } catch {
      throw new ApiError(0, { error: { message: 'No hay conexión con el servidor' } });
    }
    if (res.status === 204) return null;
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      const err = new ApiError(res.status, data);
      if (res.status === 401 && this.token && url !== '/auth/login') this.#onUnauthorized(err);
      throw err;
    }
    return data;
  }

  get(url, params) {
    const qs = params ? '?' + new URLSearchParams(Object.entries(params).filter(([, v]) => v !== '' && v != null)) : '';
    return this.request('GET', url + qs);
  }
  post(url, body) { return this.request('POST', url, body); }
  patch(url, body) { return this.request('PATCH', url, body); }
  put(url, body) { return this.request('PUT', url, body); }
  del(url) { return this.request('DELETE', url); }

  /** Descarga un archivo protegido (no se puede usar <a href> por el header Authorization). */
  /** Imagen protegida (miniatura) → URL local blob:, o null si no hay vista previa. */
  async blobUrl(url) {
    const res = await fetch(`/api${url}`, { headers: this.token ? { Authorization: `Bearer ${this.token}` } : {} });
    if (!res.ok || res.status === 204) return null;
    return URL.createObjectURL(await res.blob());
  }

  async download(url, fallbackName) {
    const res = await fetch(`/api${url}`, { headers: { Authorization: `Bearer ${this.token}` } });
    if (!res.ok) throw new ApiError(res.status, await res.json().catch(() => ({})));
    const blob = await res.blob();
    const a = Object.assign(document.createElement('a'), { href: URL.createObjectURL(blob), download: fallbackName });
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 2000);
  }
}

export const api = new ApiClient();
