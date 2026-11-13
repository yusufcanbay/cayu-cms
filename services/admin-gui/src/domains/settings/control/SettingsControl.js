import axios from '../../../libs/axios.min.js';
import { get, post, put, remove } from '../../../shared/services/Action.js';

export const loadSite          = ()      => get('/api/admin/settings/site').then(response => response.data);
export const saveSite          = (site)  => put('/api/admin/settings/site', site).then(response => response.data);
export const loadLanguages     = ()      => get('/api/admin/settings/languages').then(response => response.data);
export const loadHomePage      = ()      => get('/api/admin/settings/home-page').then(response => response.data);
export const saveHomePage      = (id)    => put('/api/admin/settings/home-page', { pageId: id }).then(response => response.data);
export const loadDesign        = ()       => get('/api/admin/settings/design').then(response => response.data);
export const saveDesign        = (design) => put('/api/admin/settings/design', design).then(response => response.data);
export const loadColors        = ()       => get('/api/admin/settings/design/colors').then(response => response.data);
export const loadThemes        = ()       => get('/api/admin/settings/design/themes').then(response => response.data);
export const loadMail          = ()       => get('/api/admin/settings/mail').then(response => response.data);
export const saveMail          = (mail)   => put('/api/admin/settings/mail', mail).then(response => response.data);
export const resetMail         = ()       => remove('/api/admin/settings/mail').then(response => response.data);
export const testMail          = (test)   => post('/api/admin/settings/mail/test', test).then(response => response.data);
export const loadWarnings      = ()         => get('/api/admin/settings/warnings').then(response => response.data);
export const saveWarnings      = (warnings) => put('/api/admin/settings/warnings', warnings).then(response => response.data);
export const loadCountry          = ()        => get('/api/admin/settings/country').then(response => response.data);
export const saveCountry          = (country) => put('/api/admin/settings/country', country).then(response => response.data);
export const loadCountryChoices   = ()        => get('/api/admin/settings/country/choices').then(response => response.data);
export const loadHealth           = ()        => get('/api/admin/health').then(response => response.data);
export const loadTimeZones        = ()        => get('/api/admin/settings/country/time-zones').then(response => response.data.all);
/** An export (ZIP) brought back — replaces the website; the report { pages, forms, media, webhooks }. */
export function importExport(file) {
    const form = new FormData();
    form.append('file', file, file.name);
    return axios.post('/api/admin/import/cayu', form).then(response => response.data);
}
