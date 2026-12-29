import { Router } from '../libs/vaadin-router.js';
import '../domains/pages/boundary/PagesPage.js';
import '../domains/editor/boundary/EditorPage.js';
import '../domains/media/boundary/MediaPage.js';
import '../domains/events/boundary/EventsPage.js';
import '../domains/pinboard/boundary/PinboardPage.js';
import '../domains/registrations/boundary/RegistrationsPage.js';
import '../domains/menu/boundary/MenuPage.js';
import '../domains/settings/boundary/SettingsPage.js';
import '../domains/design/boundary/DesignPage.js';
import '../domains/design/boundary/CustomCssPage.js';
import '../domains/users/boundary/UsersPage.js';
import '../domains/forms/boundary/FormsPage.js';
import '../domains/forms/boundary/FormBuilderPage.js';
import '../domains/audit/boundary/AuditPage.js';
import '../domains/accessibility/boundary/AccessibilityPage.js';
import '../domains/pages/boundary/SiteTemplatesPage.js';
import '../domains/pages/boundary/SiteTemplatePreviewPage.js';
import '../domains/auth/boundary/AccountPage.js';
import { isAdmin } from '../shared/session.js';

export class CayuRouter extends Router {
    constructor(outlet) {
        super(outlet);
        // Editors only edit pages and media; admin pages lead them back (the backend refuses anyway)
        const admin = (context, commands) => isAdmin() ? undefined : commands.redirect('/admin/pages');
        this.setRoutes([
            { path: '/admin/',      redirect: '/admin/pages' },
            { path: '/admin/pages',     component: 'cayu-pages-page' },
            { path: '/admin/pages/:id', component: 'cayu-editor-page' },
            { path: '/admin/media',     component: 'cayu-media-page' },
            { path: '/admin/events',    component: 'cayu-events-page' },
            { path: '/admin/pinboard',  component: 'cayu-pinboard-page' },
            { path: '/admin/registrations', component: 'cayu-registrations-page' },
            { path: '/admin/accessibility', component: 'cayu-accessibility-page' },
            { path: '/admin/account',   component: 'cayu-account-page' },
            { path: '/admin/menu',      component: 'cayu-menu-page', action: admin },
            { path: '/admin/settings',  component: 'cayu-settings-page', action: admin },
            { path: '/admin/design',    component: 'cayu-design-page', action: admin },
            { path: '/admin/design/css', component: 'cayu-custom-css-page', action: admin },
            { path: '/admin/users',     component: 'cayu-users-page', action: admin },
            { path: '/admin/forms',     component: 'cayu-forms-page', action: admin },
            { path: '/admin/forms/:id', component: 'cayu-form-builder-page', action: admin },
            { path: '/admin/audit',     component: 'cayu-audit-page', action: admin },
            { path: '/admin/site-templates',      component: 'cayu-site-templates-page', action: admin },
            { path: '/admin/site-templates/:key', component: 'cayu-site-template-preview-page', action: admin },
            { path: '(.*)',         redirect: '/admin/pages' },
        ]);
    }
}
