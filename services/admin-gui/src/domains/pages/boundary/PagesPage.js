import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { isAdmin } from '../../../shared/session.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { siteViews, isEasy, baseLanguage, pageTitle, publicPath } from '../../../shared/utils/views.js';
import { deletePage, isNotOnline, loadHomePage, loadLinkedFrom, loadPages, loadSite, publishPage, unpublishPage } from '../control/PageControl.js';
import './NewPageDialog.js';
import './SiteTemplates.js';
import './SiteLaunch.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { PAGE_STATUS, PAGE_TYPE } from '../../../shared/contracts.js';

/**
 * Page list: all pages and posts with their language views, status and actions.
 */
class PagesPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, pages: [], site: null, homePageId: null, message: null, error: null, creating: false,
            // from the red number at "Seiten": only the pages not (completely) online
            notOnlineOnly: new URLSearchParams(location.search).get('filter') === 'not-online' };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            const [pages, site, home] = await Promise.all([loadPages(), loadSite(), loadHomePage()]);
            this._set({ loading: false, pages, site, homePageId: home.pageId, error: null });
        } catch {
            this._set({ loading: false, error: get('errors.load') });
        }
    }

    async _run(action, successKey, page) {
        this._set({ message: null, error: null });
        try {
            await action(page.id);
            this._set({ message: get(successKey, { title: this._title(page) }) });
            await this._load();
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    async _delete(page) {
        // buttons and links on other pages that lead here fall away — say which pages, so they can be changed first
        const linkedFrom = await loadLinkedFrom(page.id).catch(() => []);
        const linking = linkedFrom
            .map(id => this.state.pages.find(candidate => candidate.id === id))
            .filter(Boolean)
            .map(candidate => `„${this._title(candidate)}“`);
        const text = get('pages.delete.text', { title: this._title(page) });
        const confirmed = await confirmDialog({
            title: get('pages.delete.title'),
            text: linking.length ? `${text} ${get('pages.delete.linked', { pages: linking.join(', ') })}` : text,
            confirmLabel: get('pages.delete.confirm'),
            danger: true,
        });
        if (confirmed) {
            await this._run(deletePage, 'pages.delete.done', page);
        }
    }

    /** A website from a template: not online yet — the launch box says what is missing. */
    _applied() {
        this._set({ message: get('siteTemplates.done') });
        this.querySelector('cayu-site-launch')?.refresh();
        this._load();
    }

    _launched(result) {
        this._set({ message: get('siteLaunch.launched', { count: result.published }) });
        this._load();
    }

    _title(page) {
        return pageTitle(page, this.state.site?.defaultLanguage ?? 'de');
    }

    _viewLabel(view) {
        const language = baseLanguage(view).toUpperCase();
        return isEasy(view) ? `${language} ${get('views.easy')}` : language;
    }

    _status(page) {
        if (page.status === PAGE_STATUS.DRAFT) {
            return html`<span class="pf-badge">${get('pages.status.draft')}</span>`;
        }
        if (page.unpublishedChanges) {
            return html`<span class="pf-badge pf-badge--warning">${get('pages.status.changed')}</span>`;
        }
        return html`<span class="pf-badge pf-badge--success">${get('pages.status.published')}</span>`;
    }

    _views(page) {
        const views = siteViews(this.state.site).filter(view => page.views?.[view]);
        return html`
            <ul class="cayu-views" role="list">
                ${views.map(view => {
                    const state = page.views[view];
                    const missing = state.missing.length;
                    const text = state.published
                        ? get('views.published')
                        : missing > 0 ? get('views.missing', { count: missing }) : get('views.notPublished');
                    return html`
                        <li class="pf-badge ${state.published ? 'pf-badge--success' : missing > 0 ? 'pf-badge--warning' : ''}"
                            title="${text}">
                            ${this._viewLabel(view)}<span class="pf-visually-hidden">: ${text}</span>
                        </li>`;
                })}
            </ul>
        `;
    }

    _row(page) {
        const defaultLanguage = this.state.site?.defaultLanguage ?? 'de';
        const path = publicPath(page, defaultLanguage, this.state.homePageId);
        const title = this._title(page);
        const published = page.status === PAGE_STATUS.PUBLISHED;
        return html`
            <tr>
                <td>
                    <div class="cayu-page-title-cell">
                        <span><a class="cayu-page-link" href="/admin/pages/${page.id}">${title}</a>
                            ${page.id === this.state.homePageId ? html`<span class="pf-badge">${get('pages.home')}</span>` : ''}
                            ${page.type === PAGE_TYPE.POST ? html`<span class="pf-badge">${get(`pages.type.${PAGE_TYPE.POST}`)}</span>` : ''}
                        </span>
                        ${path ? html`<span class="cayu-page-address">${path}</span>` : ''}
                    </div>
                </td>
                <td>${this._views(page)}</td>
                <td>${this._status(page)}</td>
                <td>
                    <div class="cayu-row-actions">
                        ${published && path ? html`
                            <a class="pf-icon-btn" href="${path}" target="_blank" rel="noopener"
                                aria-label="${get('pages.actions.view', { title })}" title="${get('pages.actions.viewShort')}">
                                ${icon('external-link')}
                            </a>` : ''}
                        <button class="pf-icon-btn" aria-label="${get('pages.actions.publish', { title })}"
                            title="${get('pages.actions.publishShort')}"
                            @click="${() => this._run(publishPage, 'pages.publish.done', page)}">
                            ${icon('send')}
                        </button>
                        ${published ? html`
                            <button class="pf-icon-btn" aria-label="${get('pages.actions.unpublish', { title })}"
                                title="${get('pages.actions.unpublishShort')}"
                                @click="${() => this._run(unpublishPage, 'pages.unpublish.done', page)}">
                                ${icon('arrow-back-up')}
                            </button>` : ''}
                        <button class="pf-icon-btn pf-icon-btn--danger" aria-label="${get('pages.actions.delete', { title })}"
                            title="${get('pages.actions.deleteShort')}"
                            @click="${() => this._delete(page)}">
                            ${icon('trash')}
                        </button>
                    </div>
                </td>
            </tr>
        `;
    }

    /** The router has set the address: the red number at "Seiten" leads here with ?filter=not-online. */
    onAfterEnter(routerLocation) {
        const search = routerLocation?.search ?? location.search;
        this._set({ notOnlineOnly: new URLSearchParams(search).get('filter') === 'not-online' });
    }

    /** All pages, or only those not (completely) online — kept in the address, so the red number leads here. */
    _filter(notOnlineOnly) {
        history.replaceState(null, '', notOnlineOnly ? '/admin/pages?filter=not-online' : '/admin/pages');
        this._set({ notOnlineOnly });
    }

    view() {
        const { loading, message, error, creating, site, notOnlineOnly } = this.state;
        const notOnline = this.state.pages.filter(isNotOnline);
        const pages = notOnlineOnly ? notOnline : this.state.pages;
        return html`
            <div class="pf-page">
                ${pageHeader(get('pages.title'), get('pages.subtitle'), html`
                    <button class="pf-btn pf-btn--filled" @click="${() => this._set({ creating: true, message: null })}">
                        ${icon('plus')} ${get('pages.new.button')}
                    </button>`)}

                <div aria-live="polite">
                    <cayu-notice .message="${message}"></cayu-notice>
                </div>
                ${errorBanner(error)}

                ${isAdmin() ? html`
                    <cayu-site-launch @launched="${(event) => this._launched(event.detail)}"></cayu-site-launch>` : ''}
                ${!loading && pages.length === 0 && isAdmin() ? html`
                    <cayu-site-templates @applied="${(event) => this._applied(event.detail)}"></cayu-site-templates>` : ''}

                ${notOnline.length > 0 || notOnlineOnly ? html`
                    <div class="pf-chip-set cayu-pages__filter" role="group" aria-label="${get('pages.filter.label')}">
                        <button type="button" class="pf-chip ${notOnlineOnly ? '' : 'pf-chip--selected'}" aria-pressed="${!notOnlineOnly}"
                            @click="${() => this._filter(false)}">${get('pages.filter.all', { count: this.state.pages.length })}</button>
                        <button type="button" class="pf-chip ${notOnlineOnly ? 'pf-chip--selected' : ''}" aria-pressed="${notOnlineOnly}"
                            @click="${() => this._filter(true)}">${get('pages.filter.notOnline', { count: notOnline.length })}</button>
                    </div>` : ''}

                <section class="pf-card pf-table-card" aria-labelledby="cayu-pages-caption">
                    <div class="pf-table-wrap">
                        <table class="pf-table">
                            <caption class="pf-visually-hidden" id="cayu-pages-caption">${get('pages.title')}</caption>
                            <thead>
                                <tr>
                                    <th scope="col">${get('pages.col.title')}</th>
                                    <th scope="col">${get('pages.col.views')}</th>
                                    <th scope="col">${get('pages.col.status')}</th>
                                    <th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>
                                </tr>
                            </thead>
                            <tbody>
                                ${loading ? html`<tr><td class="pf-table-center" colspan="4"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></td></tr>` : ''}
                                ${!loading && pages.length === 0 ? html`<tr><td class="pf-table-center" colspan="4">${get('pages.empty')}</td></tr>` : ''}
                                ${pages.map(page => this._row(page))}
                            </tbody>
                        </table>
                    </div>
                </section>
            </div>
            ${creating ? html`
                <cayu-new-page-dialog .language="${site?.defaultLanguage ?? 'de'}"
                    @cancel="${() => this._set({ creating: false })}"
                    @page-created="${(event) => { this._set({ creating: false, message: get('pages.new.done', { title: this._title(event.detail) }) }); this._load(); }}">
                </cayu-new-page-dialog>` : ''}

        `;
    }
}

customElements.define('cayu-pages-page', PagesPage);
