import { configureStore } from '../libs/redux-toolkit.esm.js';
import accessibility from '../domains/accessibility/entity/AccessibilitySlice.js';
import aiSettings from '../domains/accessibility/entity/AiSettingsSlice.js';
import audit from '../domains/audit/entity/AuditSlice.js';
import country from '../domains/settings/entity/CountrySlice.js';
import design from '../domains/design/entity/DesignSlice.js';
import editor from '../domains/editor/entity/EditorSlice.js';
import events from '../domains/events/entity/EventsSlice.js';
import pinboard from '../domains/pinboard/entity/PinboardSlice.js';
import registrations from '../domains/registrations/entity/RegistrationsSlice.js';
import registrationSettings from '../domains/registrations/entity/RegistrationSettingsSlice.js';
import formDelivery from '../domains/forms/entity/FormDeliverySlice.js';
import formTargets from '../domains/forms/entity/FormTargetsSlice.js';
import formBuilder from '../domains/forms/entity/FormBuilderSlice.js';
import forms from '../domains/forms/entity/FormsSlice.js';
import health from '../domains/settings/entity/HealthSlice.js';
import version from '../domains/settings/entity/VersionSlice.js';
import mail from '../domains/settings/entity/MailSlice.js';
import media from '../domains/media/entity/MediaSlice.js';
import menu from '../domains/menu/entity/MenuSlice.js';
import session from '../domains/auth/entity/SessionSlice.js';
import newPage from '../domains/pages/entity/NewPageSlice.js';
import pageCheck from '../domains/accessibility/entity/PageCheckSlice.js';
import pageList from '../domains/pages/entity/PageListSlice.js';
import pages from '../domains/pages/entity/PagesSlice.js';
import siteLaunch from '../domains/pages/entity/SiteLaunchSlice.js';
import siteVersion from '../domains/pages/entity/SiteVersionSlice.js';
import siteTemplates from '../domains/pages/entity/SiteTemplatesSlice.js';
import templatePreview from '../domains/pages/entity/TemplatePreviewSlice.js';
import wordPressImport from '../domains/pages/entity/WordPressImportSlice.js';
import settings from '../domains/settings/entity/SettingsSlice.js';
import statement from '../domains/accessibility/entity/StatementSlice.js';
import site from '../domains/settings/entity/SiteSlice.js';
import review from '../domains/review/entity/ReviewSlice.js';
import reviewSettings from '../domains/review/entity/ReviewSettingsSlice.js';
import frameSettings from '../domains/settings/entity/FrameSettingsSlice.js';
import customCss from '../domains/design/entity/CustomCssSlice.js';
import cssSiteCheck from '../domains/accessibility/entity/CssSiteCheckSlice.js';
import extensions from '../domains/extensions/entity/ExtensionsSlice.js';
import users from '../domains/users/entity/UsersSlice.js';
import signInWays from '../domains/users/entity/SignInWaysSlice.js';
import oidcSettings from '../domains/users/entity/OidcSettingsSlice.js';

/**
 * The shared state of the admin: one slice per domain (domains/<name>/entity/). Only what several elements need or
 * what should stay when the page changes lives here, also drafts of forms (draftChanged) — only the view itself (an
 * open dialog, the focus) stays in its element.
 */
const store = configureStore({
    reducer: {
        accessibility,
        aiSettings,
        audit,
        country,
        cssSiteCheck,
        customCss,
        design,
        editor,
        events,
        pinboard,
        registrations,
        registrationSettings,
        formBuilder,
        formDelivery,
        forms,
        formTargets,
        health,
        version,
        mail,
        media,
        menu,
        session,
        newPage,
        settings,
        pageCheck,
        pageList,
        pages,
        signInWays,
        oidcSettings,
        review,
        reviewSettings,
        frameSettings,
        extensions,
        site,
        siteLaunch,
        siteTemplates,
        siteVersion,
        statement,
        templatePreview,
        users,
        wordPressImport,
    },
});

export default store;
