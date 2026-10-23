/*
 * Test data over the admin API (no GUI clicks where the GUI is not under test).
 */
import { adminToken } from './token.js';

const BASE = process.env.E2E_URL ?? 'http://localhost:8480';

async function call(method, path, body) {
    const response = await fetch(BASE + path, {
        method,
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${adminToken()}` },
        body: body === undefined ? undefined : JSON.stringify(body),
    });
    if (!response.ok) {
        throw new Error(`${method} ${path} → ${response.status}: ${await response.text()}`);
    }
    return response.status === 204 ? null : response.json();
}

/** Unique slug per test run and browser, so parallel runs never collide. */
export const uniqueSlug = (prefix) => `${prefix}-${Math.random().toString(36).slice(2, 8)}`;

export const createPage = (slug, title) =>
    call('POST', '/api/admin/pages', { type: 'PAGE', translations: { de: { slug, title } } });

export const publishPage = (id) => call('POST', `/api/admin/pages/${id}/publish`);

export const deletePage = (id) => call('DELETE', `/api/admin/pages/${id}`);

export const findPageBySlug = async (slug) =>
    (await call('GET', '/api/admin/pages')).find((page) => page.translations.de?.slug === slug) ?? null;

export const loadMenu = (menu) => call('GET', `/api/admin/menus/${menu}`);

export const saveMenu = (menu, items) => call('PUT', `/api/admin/menus/${menu}`, items);

/** Page with given views ({de: {title}}; slug added for languages) and blocks. */
export const createPageWith = (slug, translations, blocks) => {
    const withSlugs = Object.fromEntries(Object.entries(translations).map(([view, t]) =>
        [view, view.endsWith('-x-easy') ? t : { slug: view === 'de' ? slug : `${slug}-${view}`, ...t }]));
    return call('POST', '/api/admin/pages', { type: 'PAGE', translations: withSlugs, content: { blocks } });
};

export const loadPage = (id) => call('GET', `/api/admin/pages/${id}`);

export const deleteMedia = (id) => call('DELETE', `/api/admin/media/${id}`);

export const findMediaByName = async (fileName) =>
    (await call('GET', '/api/admin/media')).find((media) => media.fileName === fileName) ?? null;

export const loadSite = () => call('GET', '/api/admin/settings/site');

export const saveSite = (site) => call('PUT', '/api/admin/settings/site', site);

export const loadDesign = () => call('GET', '/api/admin/settings/design');

export const saveDesign = (design) => call('PUT', '/api/admin/settings/design', design);

export const createUser = (name, role) => call('POST', '/api/admin/users', { name, role });

export const deleteUser = (id) => call('DELETE', `/api/admin/users/${id}`);
