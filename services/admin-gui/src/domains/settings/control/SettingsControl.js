import { get, put } from '../../../shared/services/Action.js';

export const loadSite          = ()      => get('/api/admin/settings/site').then(r => r.data);
export const saveSite          = (site)  => put('/api/admin/settings/site', site).then(r => r.data);
export const loadLanguages     = ()      => get('/api/admin/settings/languages').then(r => r.data);
export const loadHomePage      = ()      => get('/api/admin/settings/home-page').then(r => r.data);
export const saveHomePage      = (id)    => put('/api/admin/settings/home-page', { pageId: id }).then(r => r.data);
export const loadDesign        = ()       => get('/api/admin/settings/design').then(r => r.data);
export const saveDesign        = (design) => put('/api/admin/settings/design', design).then(r => r.data);
export const loadColors        = ()       => get('/api/admin/settings/design/colors').then(r => r.data);
export const loadThemes        = ()       => get('/api/admin/settings/design/themes').then(r => r.data);
