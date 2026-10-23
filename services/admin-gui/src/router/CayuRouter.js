import { Router } from '../libs/vaadin-router.js';
import '../domains/pages/boundary/PagesPage.js';
import '../domains/editor/boundary/EditorPage.js';
import '../domains/media/boundary/MediaPage.js';

export class CayuRouter extends Router {
    constructor(outlet) {
        super(outlet);
        this.setRoutes([
            { path: '/admin/',      redirect: '/admin/pages' },
            { path: '/admin/pages',     component: 'cayu-pages-page' },
            { path: '/admin/pages/:id', component: 'cayu-editor-page' },
            { path: '/admin/media',     component: 'cayu-media-page' },
            { path: '(.*)',         redirect: '/admin/pages' },
        ]);
    }
}
