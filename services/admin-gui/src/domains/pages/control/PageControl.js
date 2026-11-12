import axios from '../../../libs/axios.min.js';
import { get, post, put, remove } from '../../../shared/services/Action.js';
import { addEntry } from '../../menu/control/MenuModel.js';
import { MENU, PAGE_STATUS } from '../../../shared/contracts.js';

export const loadPages     = ()         => get('/api/admin/pages').then(response => response.data);
/** Something about which pages are online changed — the number of pages not online (Sidebar) is counted again. */
export const PAGES_CHANGED = 'cayu-pages-changed';
const changed = (result) => {
    window.dispatchEvent(new CustomEvent(PAGES_CHANGED));
    return result;
};

export const createPage    = (page)     => post('/api/admin/pages', page).then(response => changed(response.data));
export const publishPage   = (id)       => post(`/api/admin/pages/${id}/publish`).then(response => changed(response.data));
export const unpublishPage = (id)       => post(`/api/admin/pages/${id}/unpublish`).then(response => changed(response.data));
export const deletePage    = (id)       => remove(`/api/admin/pages/${id}`).then(changed);

/** Pages not (completely) online: drafts and pages with changes not published yet. */
export const isNotOnline = (page) => page.status === PAGE_STATUS.DRAFT || page.unpublishedChanges === true;
export const loadLinkedFrom = (id)      => get(`/api/admin/pages/${id}/linked-from`).then(response => response.data);
export const loadSite      = ()         => get('/api/admin/settings/site').then(response => response.data);
export const loadHomePage  = ()         => get('/api/admin/settings/home-page').then(response => response.data);
export const loadMenu      = (menu)     => get(`/api/admin/menus/${menu}`).then(response => response.data);
export const saveMenu      = (menu, items) => put(`/api/admin/menus/${menu}`, items).then(response => response.data);

/**
 * Adds a page to the main menu, label = page title in the given language: at the end, or as the last sub entry of
 * the main entry at mainIndex.
 */
export async function addToMainMenu(pageId, language, label, mainIndex = null) {
    const items = await loadMenu(MENU.MAIN);
    addEntry(items, { labels: { [language]: label }, pageId, url: null }, mainIndex);
    return saveMenu(MENU.MAIN, items);
}

export const loadPage       = (id)       => get(`/api/admin/pages/${id}`).then(response => response.data);
export const savePage       = (id, body) => put(`/api/admin/pages/${id}`, body).then(response => response.data);
export const loadPreview    = (id, view) => get(`/api/admin/pages/${id}/preview?view=${encodeURIComponent(view)}`).then(response => response.data);
/** The draft as the website will show it — no edit marks (the design preview has no editor around it). */
export const loadWebsitePreview = (id, view) =>
    get(`/api/admin/pages/${id}/preview/website?view=${encodeURIComponent(view)}`).then(response => response.data);
export const loadRevisions  = (id)       => get(`/api/admin/pages/${id}/revisions`).then(response => response.data);
export const loadRevisionPreview = (id, revisionId, view) =>
    get(`/api/admin/pages/${id}/revisions/${revisionId}/preview?view=${encodeURIComponent(view)}`).then(response => response.data);
export const restoreRevision = (id, revisionId) => post(`/api/admin/pages/${id}/revisions/${revisionId}/restore`).then(response => response.data);
export const loadComponents = ()         => get('/api/admin/components').then(response => response.data);
export const loadIcons      = ()         => get('/api/admin/components/icons').then(response => response.data);
export const loadForms      = ()         => get('/api/admin/forms').then(response => response.data);

export const loadPageTemplates  = ()                => get('/api/admin/page-templates').then(response => response.data);
export const savePageTemplate   = (name, pageId)    => post('/api/admin/page-templates', { name, pageId }).then(response => response.data);
export const deletePageTemplate = (id)              => remove(`/api/admin/page-templates/${id}`);

/** Name of a template: built-in ones are named in the admin's language, own ones by whoever saved them. */
export const templateName = (template, translate) => template.builtIn ? translate(`pages.templates.${template.id}.name`) : template.name;

/** WordPress export file → report { pages, posts, media, skipped, warnings } (all taken over as drafts). */
export function importWordPress(file) {
    const form = new FormData();
    form.append('file', file, file.name);
    return axios.post('/api/admin/import/wordpress', form).then(response => response.data);
}

/** Whole websites to start from — while the website is empty. */
export const loadSiteTemplates  = ()            => get('/api/admin/site-templates').then(response => response.data);
/** The website as it is now, kept as an own template { name, description }. */
export const saveSiteTemplate   = (template)    => post('/api/admin/site-templates', template).then(response => response.data);
export const updateSiteTemplate = (key, template) => put(`/api/admin/site-templates/${key}`, template).then(response => response.data);
export const deleteSiteTemplate = (key)         => remove(`/api/admin/site-templates/${key}`);
/** A template as ZIP to take to another CaYu (a built-in one takes along what the admin calls it). */
export const siteTemplateDownloadUrl = (template, translate) => template.own ? `/api/admin/site-templates/${template.key}/download`
    : `/api/admin/site-templates/${template.key}/download?name=${encodeURIComponent(siteTemplateName(template, translate))}`
        + `&description=${encodeURIComponent(siteTemplateText(template, translate))}`;
/** A ZIP made by "download" into the collection. */
export function uploadSiteTemplate(file) {
    const form = new FormData();
    form.append('file', file, file.name);
    return axios.post('/api/admin/site-templates/import', form).then(response => response.data);
}
/** The website becomes the template, to work on it — kept before as its own template or as backupName. */
export const openSiteTemplate   = (key, backupName) => post(`/api/admin/site-templates/${key}/edit`, { backupName }).then(response => response.data);
/** A template before it is applied: its pages [{ path, title }], one page as HTML. */
export const loadTemplatePages  = (key)         => get(`/api/admin/site-templates/${key}/preview/pages`).then(response => response.data);
export const loadTemplatePage   = (key, path)   => get(`/api/admin/site-templates/${key}/preview?path=${encodeURIComponent(path)}`).then(response => response.data);
/** Name and description of a website template: built-in ones in the admin's language, own ones as they were saved. */
export const siteTemplateName = (template, translate) => template.own ? template.name : translate(`siteTemplates.items.${template.key}.name`);
export const siteTemplateText = (template, translate) => template.own ? template.description : translate(`siteTemplates.items.${template.key}.description`);
export const applySiteTemplate  = (key, basics) => post(`/api/admin/site-templates/${key}/apply`, basics).then(response => response.data);
export const loadLaunch         = ()            => get('/api/admin/site-templates/launch').then(response => response.data);
export const launchSite         = ()            => post('/api/admin/site-templates/launch').then(response => response.data);
/** A new version of the website beside the one online: { started, since }. */
export const loadSiteVersion  = ()     => get('/api/admin/site-version').then(response => response.data);
export const startSiteVersion = ()     => post('/api/admin/site-version').then(response => response.data);
/** The new version online; { published }. */
export const putSiteVersionOnline = () => post('/api/admin/site-version/online').then(response => response.data);
/** The new version kept as an own template { name }, the website online back. */
export const putSiteVersionBack   = (name) => post('/api/admin/site-version/back', { name }).then(response => response.data);
