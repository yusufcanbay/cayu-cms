import { Router } from '../libs/vaadin-router.js';
import '../domains/pages/boundary/PagesPage.js';

export class CayuRouter extends Router {
    constructor(outlet) {
        super(outlet);
        this.setRoutes([
            { path: '/admin/',      redirect: '/admin/pages' },
            { path: '/admin/pages', component: 'cayu-pages-page' },
            { path: '(.*)',         redirect: '/admin/pages' },
        ]);
    }
}
