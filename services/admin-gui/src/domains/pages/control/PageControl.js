import { get, post, put, remove, upload } from '../../../shared/services/Action.js';
import { addEntry, canHaveSubEntries } from '../../menu/entity/MenuModel.js';
import { MENU } from '../../../shared/contracts.js';
import store from '../../../store/Store.js';
import { pagesLoaded } from '../entity/PagesSlice.js';

export { isNotOnline } from '../entity/PagesSlice.js';
export { loadHomePage, loadSite } from '../../settings/control/SettingsControl.js';

/** How often the pages were asked for: every change does it again, and an older answer may come after a newer one. */
let pagesAsked = 0;

/** All pages, also into the store unless newer ones were asked for since (a copy: the store freezes what it holds, the caller may change its own). */
export async function loadPages() {
    pagesAsked += 1;
    const turn = pagesAsked;
    const { data } = await get('/api/admin/pages');
    if (turn === pagesAsked) {
        store.dispatch(pagesLoaded(structuredClone(data)));
    }
    return data;
}

/** Something about which pages are online changed: the list in the store (the number at "Seiten") is loaded again. */
const changed = (result) => {
    // the change itself worked: a failed reload only keeps the old number, the pages list says what is wrong
    loadPages().catch(() => {});
    return result;
};

export const createPage    = (page)     => post('/api/admin/pages', page).then(response => changed(response.data));
export const publishPage   = (id)       => post(`/api/admin/pages/${id}/publish`).then(response => changed(response.data));
export const unpublishPage = (id)       => post(`/api/admin/pages/${id}/unpublish`).then(response => changed(response.data));
export const discardPage   = (id)       => post(`/api/admin/pages/${id}/discard`).then(response => changed(response.data));
export const deletePage    = (id)       => remove(`/api/admin/pages/${id}`).then(changed);

export const loadLinkedFrom = (id)      => get(`/api/admin/pages/${id}/linked-from`).then(response => response.data);
/** Whether the footer (draft or online) leads to the page — asked before deleting it. */
export const loadInFooter = (id)        => get(`/api/admin/pages/${id}/in-footer`).then(response => response.data);
export const loadMenu      = (menu)     => get(`/api/admin/menus/${menu}`).then(response => response.data);
export const saveMenu      = (menu, items) => put(`/api/admin/menus/${menu}`, items).then(response => response.data);

/**
 * Adds a page to the main menu, label = page title in the given language: at the end, or as the last sub entry of parent,
 * an entry of the menu as it was shown. It is looked up in the menu of now, where it may have moved; false when it is gone
 * or can no longer have sub entries — then the menu stays as it is.
 */
export async function addToMainMenu(pageId, language, label, parent = null) {
    const items = await loadMenu(MENU.MAIN);
    const parentIndex = parent ? indexOfEntry(items, parent) : null;
    if (parentIndex === NOT_IN_MENU || (parent && !canHaveSubEntries(items, parentIndex))) {
        return false;
    }
    addEntry(items, { labels: { [language]: label }, pageId, url: null }, parentIndex);
    await saveMenu(MENU.MAIN, items);
    return true;
}

/** What findIndex says when nothing was found. */
const NOT_IN_MENU = -1;

/** Where an entry shown before is in the menu now: the one that leads to the same place under the same name. */
function indexOfEntry(items, entry) {
    const labels = JSON.stringify(entry.labels);
    return items.findIndex(item => item.pageId === entry.pageId && item.url === entry.url && JSON.stringify(item.labels) === labels);
}

export const loadPage       = (id)       => get(`/api/admin/pages/${id}`).then(response => response.data);
export const savePage       = (id, body) => put(`/api/admin/pages/${id}`, body).then(response => response.data);
export const loadPreview    = (id, view) => get(`/api/admin/pages/${id}/preview?view=${encodeURIComponent(view)}`).then(response => response.data);
/** The draft as the website will show it — no edit marks (the design preview has no editor around it). */
export const loadWebsitePreview = (id, view) =>
    get(`/api/admin/pages/${id}/preview/website?view=${encodeURIComponent(view)}`).then(response => response.data);
/** The same with a design that is only tried out — nothing is saved. */
export const loadDesignPreview = (id, view, design) =>
    post(`/api/admin/pages/${id}/preview/website?view=${encodeURIComponent(view)}`, design).then(response => response.data);
export const loadRevisions  = (id)       => get(`/api/admin/pages/${id}/revisions`).then(response => response.data);
export const loadRevisionPreview = (id, revisionId, view) =>
    get(`/api/admin/pages/${id}/revisions/${revisionId}/preview?view=${encodeURIComponent(view)}`).then(response => response.data);
export const restoreRevision = (id, revisionId) => post(`/api/admin/pages/${id}/revisions/${revisionId}/restore`).then(response => response.data);
export const loadComponents = ()         => get('/api/admin/components').then(response => response.data);
export const loadIcons      = ()         => get('/api/admin/components/icons').then(response => response.data);
/** Blocks of programs next to CaYu (e.g. a shop) — none while the frame for other programs is off. */
export const loadExtensionBlocks = () => get('/api/admin/extension-blocks').then(response => response.data);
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
    return upload('/api/admin/import/wordpress', form).then(response => response.data);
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
    return upload('/api/admin/site-templates/import', form).then(response => response.data);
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
