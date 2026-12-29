import { html } from '../../libs/lit-html.js';
import BaseElement from '../../BaseElement.js';
import { get } from '../../App.js';
import { hasIcon, icon } from '../../shared/icons.js';
import { isAdmin, productName } from '../../shared/session.js';
import { loadPages } from '../pages/control/PageControl.js';
import { notOnlineCount } from '../pages/entity/PagesSlice.js';
import { loadExtensions } from '../extensions/control/ExtensionRequests.js';
import store from '../../store/Store.js';

// Tablet and smaller: icon rail by default, full navigation opens over the content
const COMPACT = window.matchMedia('(max-width: 1279px)');

class Sidebar extends BaseElement {
    constructor() {
        super();
        this._expanded = !COMPACT.matches;
    }

    /** The pages in the store: how many are not (completely) online is the red number at "Seiten". */
    extractState(state) {
        return { notOnline: notOnlineCount(state.pages.list), extensions: state.extensions.list, limited: !state.session.area.whole };
    }

    connectedCallback() {
        this._onRouteChange = () => {
            if (COMPACT.matches) {
                this._expanded = false;
            }
            this.triggerViewUpdate();
        };
        this._onCompactChange = () => {
            this._expanded = !COMPACT.matches;
            this.triggerViewUpdate();
        };
        this._onKeydown = (event) => {
            if (event.key === 'Escape') {
                this._closeOverlay();
            }
        };
        window.addEventListener('vaadin-router-location-changed', this._onRouteChange);
        window.addEventListener('keydown', this._onKeydown);
        COMPACT.addEventListener('change', this._onCompactChange);
        super.connectedCallback();
        // no number on a failure: the pages list itself says what is wrong
        loadPages().catch(() => {});
        // other programs next to CaYu: run by admins, only they get their entries
        if (isAdmin()) {
            store.dispatch(loadExtensions());
        }
    }

    disconnectedCallback() {
        window.removeEventListener('vaadin-router-location-changed', this._onRouteChange);
        window.removeEventListener('keydown', this._onKeydown);
        COMPACT.removeEventListener('change', this._onCompactChange);
        super.disconnectedCallback();
    }

    _toggleMenu() {
        this._expanded = !this._expanded;
        this.triggerViewUpdate();
    }

    _closeOverlay() {
        if (COMPACT.matches && this._expanded) {
            this._expanded = false;
            this.triggerViewUpdate();
        }
    }

    view() {
        const path = location.pathname.replace(/^\/admin/, '') || '/';
        const isActive = (href) => path === href || path.startsWith(href + '/');
        const items = [
            { href: '/pages', icon: 'file-text', label: get('nav.pages') },
            { href: '/media', icon: 'photo',     label: get('nav.media') },
            { href: '/events', icon: 'calendar', label: get('nav.events') },
            { href: '/registrations', icon: 'clipboard-list', label: get('nav.registrations') },
            // the pinboard belongs to the whole website: the server refuses it to people limited to areas
            ...(this.state.limited ? [] : [{ href: '/pinboard', icon: 'pin', label: get('nav.pinboard') }]),
            { href: '/accessibility', icon: 'accessible', label: get('nav.accessibility') },
            ...(isAdmin() ? [
                { href: '/menu',     icon: 'list',     label: get('nav.menus') },
                { href: '/forms',    icon: 'mail',     label: get('nav.forms') },
                { href: '/design',   icon: 'palette',  label: get('nav.design') },
                { href: '/site-templates', icon: 'template', label: get('nav.siteTemplates') },
                { href: '/settings', icon: 'settings', label: get('nav.settings') },
                { href: '/users',    icon: 'users',    label: get('nav.users') },
                { href: '/audit',    icon: 'clipboard-list', label: get('nav.audit') },
            ] : []),
        ];
        const overlay = COMPACT.matches && this._expanded;
        return html`
            ${overlay ? html`<div class="pf-nav-scrim" @click="${() => this._closeOverlay()}"></div>` : ''}
            <nav class="pf-nav ${this._expanded ? '' : 'pf-nav--rail'} ${overlay ? 'pf-nav--overlay' : ''}"
                aria-label="${get('nav.label')}">
                <div class="pf-nav__brand">
                    <button class="pf-icon-btn pf-nav__menu"
                        aria-label="${get('nav.menu')}" title="${get('nav.menu')}"
                        aria-expanded="${this._expanded}"
                        @click="${() => this._toggleMenu()}">
                        ${icon('menu', 24)}
                    </button>
                    <span class="pf-nav__logo">${icon('world', 24)}</span>
                    <span class="pf-nav__name">${productName()}</span>
                </div>
                <ul class="pf-nav__list">
                    ${items.map(item => html`
                        <li class="cayu-nav-entry">
                            <a class="pf-nav__item ${isActive(item.href) ? 'pf-nav__item--active' : ''}"
                                href="/admin${item.href}"
                                title="${this._expanded ? '' : item.label}"
                                aria-label="${item.label}"
                                aria-current="${isActive(item.href) ? 'page' : 'false'}">
                                ${icon(item.icon, 24)}
                                <span class="pf-nav__label">${item.label}</span>
                            </a>
                            ${item.href === '/pages' && this.state.notOnline > 0 ? html`
                                <a class="cayu-nav-count" href="/admin/pages?filter=not-online"
                                    aria-label="${get('nav.notOnline', { count: this.state.notOnline })}" title="${get('nav.notOnline', { count: this.state.notOnline })}">
                                    ${this.state.notOnline}</a>` : ''}
                        </li>
                    `)}
                    ${this.state.extensions.map(entry => html`
                        <li class="cayu-nav-entry">
                            <a class="pf-nav__item" href="${entry.href}" router-ignore
                                title="${this._expanded ? '' : entry.name}"
                                aria-label="${entry.name}">
                                ${icon(hasIcon(entry.icon) ? entry.icon : 'external-link', 24)}
                                <span class="pf-nav__label">${entry.name}</span>
                            </a>
                        </li>
                    `)}
                </ul>
            </nav>
        `;
    }
}

customElements.define('cayu-sidebar', Sidebar);
