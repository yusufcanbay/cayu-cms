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

/** Removes the own page templates of that name — also those a failed test left behind. */
export async function deletePageTemplatesNamed(name) {
    const templates = await call('GET', '/api/admin/page-templates');
    for (const template of templates.filter(candidate => candidate.name === name)) {
        await call('DELETE', `/api/admin/page-templates/${template.id}`);
    }
}

export const findPageBySlug = async (slug) =>
    (await call('GET', '/api/admin/pages')).find((page) => page.translations.de?.slug === slug) ?? null;

export const loadMenu = (menu) => call('GET', `/api/admin/menus/${menu}`);

export const saveMenu = (menu, items) => call('PUT', `/api/admin/menus/${menu}`, items);

/** Page (or post) with given views ({de: {title}}; slug added for languages) and blocks. */
export const createPageWith = (slug, translations, blocks, type = 'PAGE') => {
    const withSlugs = Object.fromEntries(Object.entries(translations).map(([view, translation]) =>
        [view, view.endsWith('-x-easy') ? translation : { slug: view === 'de' ? slug : `${slug}-${view}`, ...translation }]));
    return call('POST', '/api/admin/pages', { type, translations: withSlugs, content: { blocks } });
};

export const loadPage = (id) => call('GET', `/api/admin/pages/${id}`);

export const loadPages = () => call('GET', '/api/admin/pages');

export const loadHomePage = () => call('GET', '/api/admin/settings/home-page');

export const saveHomePage = (homePage) => call('PUT', '/api/admin/settings/home-page', homePage);

export const loadMediaList = () => call('GET', '/api/admin/media');

/** The blocks of programs next to CaYu — none while the frame for other programs is off. */
export const loadExtensionBlocks = () => call('GET', '/api/admin/extension-blocks');

export const loadForms = () => call('GET', '/api/admin/forms');

export const deleteMedia = (id) => call('DELETE', `/api/admin/media/${id}`);

export const findMediaByName = async (fileName) =>
    (await call('GET', '/api/admin/media')).find((media) => media.fileName === fileName) ?? null;

export const loadSite = () => call('GET', '/api/admin/settings/site');

/** The addresses of the website, the main one first — shared by all contact boxes. */
export const loadAddresses = () => call('GET', '/api/admin/addresses');

export const createAddress = (address) => call('POST', '/api/admin/addresses', address);

export const deleteAddress = (id) => call('DELETE', `/api/admin/addresses/${id}`);

export const saveAddress = (id, address) => call('PUT', `/api/admin/addresses/${id}`, address);

/** The footer being edited (ticket #45): {footer, changed}. */
export const loadFooter = () => call('GET', '/api/admin/footer');

/** Saves the footer draft — the website keeps its footer until it is published. */
export const saveFooter = (footer) => call('PUT', '/api/admin/footer', footer);

/** Puts the footer draft online and rebuilds the website. */
export const publishFooter = () => call('POST', '/api/admin/footer/publish');

/** Draft and online footer exactly as stored ({draft, published, social}: null where never saved, social the profiles online) — to put back after a test. */
export const loadStoredFooter = () => call('GET', '/api/admin/footer/stored');

/** Puts back what loadStoredFooter gave, then the website is rebuilt. */
export const restoreFooter = (stored) => call('PUT', '/api/admin/footer/stored', stored);

export const saveSite = (site) => call('PUT', '/api/admin/settings/site', site);

export const loadDesign = () => call('GET', '/api/admin/settings/design');

export const saveDesign = (design) => call('PUT', '/api/admin/settings/design', design);

/** Own CSS for experts (ticket #20): { css, active }. */
export const loadCustomCss = () => call('GET', '/api/admin/settings/custom-css');

export const saveCustomCss = (customCss) => call('PUT', '/api/admin/settings/custom-css', customCss);

export const createUser = (name, role) => call('POST', '/api/admin/users', { name, role });

export const deleteUser = (id) => call('DELETE', `/api/admin/users/${id}`);

/** Whether the website has an admin who can sign in — only then can a test remove the admins it signed up itself. */
export const hasAdminWhoCanSignIn = async () =>
    (await call('GET', '/api/admin/users')).some(user => user.role === 'ADMIN' && (user.passkeys > 0 || user.password));

/** The four-eyes principle (ticket #8) on or off. */
export const setReview = (enabled) => call('PUT', '/api/admin/review/settings', { enabled });

/** Areas of a person of the editorial team (ticket #34): only these pages and their sub-pages; [] = the whole website. */
export const setAreas = (id, pages) => call('PUT', `/api/admin/users/${id}/areas`, { pages });

/** Uploads a file with the admin token — no person uploaded it, so for people with areas it is someone else's. */
export async function uploadMediaFile(name, mimeType, bytes) {
    const form = new FormData();
    form.append('file', new Blob([bytes], { type: mimeType }), name);
    const response = await fetch(BASE + '/api/admin/media', { method: 'POST', headers: { Authorization: `Bearer ${adminToken()}` }, body: form });
    if (!response.ok) {
        throw new Error(`POST /api/admin/media → ${response.status}: ${await response.text()}`);
    }
    return response.json();
}

/** Back to the mail server of the installation (the settings test changes it). */
export const resetMailServer = () => call('DELETE', '/api/admin/settings/mail');

/** Where the mails of a warning go: { to, defaultTo } — to = "" means the mail address of the main address. */
export const loadWarnings = () => call('GET', '/api/admin/settings/warnings');

export const saveWarnings = (warnings) => call('PUT', '/api/admin/settings/warnings', warnings);

export const createForm = (form) => call('POST', '/api/admin/forms', form);

export const deleteForm = (id) => call('DELETE', `/api/admin/forms/${id}`);

export const loadStatement = () => call('GET', '/api/admin/accessibility/statement');

export const loadSignLanguage = () => call('GET', '/api/admin/accessibility/sign-language');

export const chooseSignLanguage = (pageId) => call('PUT', '/api/admin/accessibility/sign-language', { pageId });

export const saveStatement = (statement) => call('PUT', '/api/admin/accessibility/statement', statement);

export const deleteStatement = () => call('DELETE', '/api/admin/accessibility/statement');

export const loadWords = () => call('GET', '/api/admin/accessibility/words');

/** Puts the own words of the checks back as they were (from loadWords). */
export async function restoreWords(languages) {
    for (const { language, vagueLinks, emptyAlts } of languages) {
        await call('PUT', '/api/admin/accessibility/words', { language,
            vagueLinks: { add: vagueLinks.add, ignore: vagueLinks.ignore }, emptyAlts: { add: emptyAlts.add, ignore: emptyAlts.ignore } });
    }
}

export const loadAiSettings = () => call('GET', '/api/admin/accessibility/ai/settings');

export const saveAiSettings = (settings) => call('PUT', '/api/admin/accessibility/ai/settings', settings);

export const savePage = (id, page) => call('PUT', `/api/admin/pages/${id}`, page);

/** A published page with its own small contact form — each test its own, so rate limits never collide. */
export async function pageWithForm(slugPrefix) {
    const form = await createForm({
        name: `E2E ${slugPrefix}`, recipientEmail: 'e2e@example.org',
        definition: { fields: [
            { id: 'name', type: 'text', label: { de: 'Ihr Name', en: 'Your name' }, required: true, autocomplete: 'name' },
            { id: 'email', type: 'email', label: { de: 'E-Mail', en: 'Email' }, required: true, autocomplete: 'email' },
            { id: 'subject', type: 'select', label: { de: 'Anliegen', en: 'Subject' }, required: true, options: [
                { value: 'termin', label: { de: 'Termin', en: 'Appointment' } }] },
            { id: 'message', type: 'textarea', label: { de: 'Nachricht', en: 'Message' }, required: true },
            { id: 'consent', type: 'consent' },
        ], successMessage: { de: 'Danke vom Test!', en: 'Thanks from the test!' } },
    });
    const slug = uniqueSlug(slugPrefix);
    const page = await call('POST', '/api/admin/pages', { type: 'PAGE',
        translations: { de: { slug, title: 'Formular-Test' }, en: { slug: `${slug}-en`, title: 'Form test' } },
        content: { blocks: [{ type: 'form', id: 'f1', data: { form: form.id } }] } });
    await publishPage(page.id);
    return { form, page, slug };
}

export async function removePageWithForm({ form, page }) {
    await deletePage(page.id);
    await deleteForm(form.id);
}

/** Uploads a file (Buffer; image unless `type` says otherwise) with alt texts per view and returns the medium. */
export async function uploadMedia(fileName, buffer, altTexts = {}, type = 'image/png') {
    const body = new FormData();
    body.append('file', new Blob([buffer], { type }), fileName);
    const response = await fetch(BASE + '/api/admin/media', {
        method: 'POST', headers: { Authorization: `Bearer ${adminToken()}` }, body });
    if (!response.ok) {
        throw new Error(`upload ${fileName} → ${response.status}: ${await response.text()}`);
    }
    const media = await response.json();
    return Object.keys(altTexts).length ? call('PUT', `/api/admin/media/${media.id}`, { fileName: media.fileName, altTexts }) : media;
}

/** Dates of the calendar and their categories (ticket #32). */
export const loadEvents = () => call('GET', '/api/admin/events');

export const deleteEvent = (id) => call('DELETE', `/api/admin/events/${id}`);

export const loadEventCategories = () => call('GET', '/api/admin/event-categories');

export const deleteEventCategory = (id) => call('DELETE', `/api/admin/event-categories/${id}`);

export const setEventCategories = (id, categories) => call('PUT', `/api/admin/users/${id}/event-categories`, { categories });

export const createEventCategory = (name) => call('POST', '/api/admin/event-categories', { names: { de: name } });

export const createEvent = (event) => call('POST', '/api/admin/events', event);

/** The notes of the pinboard (ticket #55). */
export const loadNotes = () => call('GET', '/api/admin/pinboard-notes');

export const createNote = (note) => call('POST', '/api/admin/pinboard-notes', note);

export const deleteNote = (id) => call('DELETE', `/api/admin/pinboard-notes/${id}`);

/** The settings of the registration for dates: { keepDays, notifyEmail, adminsOnly, privacyPage }. */
export const loadRegistrationSettings = () => call('GET', '/api/admin/registrations/settings');

export const saveRegistrationSettings = (settings) => call('PUT', '/api/admin/registrations/settings', settings);
