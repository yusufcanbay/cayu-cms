import { configureStore } from '../libs/redux-toolkit.esm.js';
import audit from '../domains/audit/entity/AuditSlice.js';
import country from '../domains/settings/entity/CountrySlice.js';
import forms from '../domains/forms/entity/FormsSlice.js';
import health from '../domains/settings/entity/HealthSlice.js';
import mail from '../domains/settings/entity/MailSlice.js';
import media from '../domains/media/entity/MediaSlice.js';
import menu from '../domains/menu/entity/MenuSlice.js';
import session from '../domains/auth/entity/SessionSlice.js';
import pages from '../domains/pages/entity/PagesSlice.js';
import settings from '../domains/settings/entity/SettingsSlice.js';
import site from '../domains/settings/entity/SiteSlice.js';
import users from '../domains/users/entity/UsersSlice.js';

/**
 * The shared state of the admin: one slice per domain (domains/<name>/entity/). Only what several elements need or
 * what should stay when the page changes lives here, also drafts of forms (draftChanged) — only the view itself (an
 * open dialog, the focus) stays in its element.
 */
const store = configureStore({
    reducer: {
        audit,
        country,
        forms,
        health,
        mail,
        media,
        menu,
        session,
        settings,
        pages,
        site,
        users,
    },
});

export default store;
