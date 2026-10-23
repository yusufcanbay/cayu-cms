import { get, post, put, remove } from '../../../shared/services/Action.js';

export const loadPages     = ()         => get('/api/admin/pages').then(r => r.data);
export const createPage    = (page)     => post('/api/admin/pages', page).then(r => r.data);
export const publishPage   = (id)       => post(`/api/admin/pages/${id}/publish`).then(r => r.data);
export const unpublishPage = (id)       => post(`/api/admin/pages/${id}/unpublish`).then(r => r.data);
export const deletePage    = (id)       => remove(`/api/admin/pages/${id}`);
export const loadSite      = ()         => get('/api/admin/settings/site').then(r => r.data);
export const loadHomePage  = ()         => get('/api/admin/settings/home-page').then(r => r.data);
export const loadMenu      = (menu)     => get(`/api/admin/menus/${menu}`).then(r => r.data);
export const saveMenu      = (menu, items) => put(`/api/admin/menus/${menu}`, items).then(r => r.data);

/** Appends a page to the main menu, label = page title in the given language. */
export async function addToMainMenu(pageId, language, label) {
    const items = await loadMenu('MAIN');
    return saveMenu('MAIN', [...items, { labels: { [language]: label }, pageId }]);
}
