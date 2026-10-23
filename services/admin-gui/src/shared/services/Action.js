import axios from '../../libs/axios.min.js';

// Same origin: the admin is served by core (or through Caddy) next to /api/admin
const api = axios.create({ headers: { 'Content-Type': 'application/json' } });

// 401 = not (or no longer) signed in → AdminRoot shows the login
api.interceptors.response.use((res) => res, (err) => {
    if (err.response?.status === 401 && !err.config?.url?.startsWith('/api/auth/')) {
        window.dispatchEvent(new Event('cayu-unauthorized'));
    }
    return Promise.reject(err);
});

export const get    = (url)        => api.get(url);
export const post   = (url, data)  => api.post(url, data);
export const put    = (url, data)  => api.put(url, data);
export const remove = (url)        => api.delete(url);

/** Stable error code of the admin API ({"code": "page.slugTaken"}), or null. */
export const errorCode = (err) => err?.response?.data?.code ?? null;
