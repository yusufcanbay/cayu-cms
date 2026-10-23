import axios from '../../libs/axios.min.js';

// Same origin: the admin is served by core (or through Caddy) next to /api/admin
const api = axios.create({ headers: { 'Content-Type': 'application/json' } });

export const get    = (url)        => api.get(url);
export const post   = (url, data)  => api.post(url, data);
export const put    = (url, data)  => api.put(url, data);
export const remove = (url)        => api.delete(url);

/** Stable error code of the admin API ({"code": "page.slugTaken"}), or null. */
export const errorCode = (err) => err?.response?.data?.code ?? null;
