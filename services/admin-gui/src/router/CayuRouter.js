import { Router } from '../libs/vaadin-router.js';
import '../domains/pages/boundary/PagesPage.js';
import '../domains/editor/boundary/EditorPage.js';
import '../domains/media/boundary/MediaPage.js';
import '../domains/menu/boundary/MenuPage.js';
import '../domains/settings/boundary/SettingsPage.js';
import '../domains/design/boundary/DesignPage.js';

export class CayuRouter extends Router {
    constructor(outlet) {
        super(outlet);
        this.setRoutes([
            { path: '/admin/',      redirect: '/admin/pages' },
            { path: '/admin/pages',     component: 'cayu-pages-page' },
            { path: '/admin/pages/:id', component: 'cayu-editor-page' },
            { path: '/admin/media',     component: 'cayu-media-page' },
            { path: '/admin/menu',      component: 'cayu-menu-page' },
            { path: '/admin/settings',  component: 'cayu-settings-page' },
            { path: '/admin/design',    component: 'cayu-design-page' },
            { path: '(.*)',         redirect: '/admin/pages' },
        ]);
    }
}
