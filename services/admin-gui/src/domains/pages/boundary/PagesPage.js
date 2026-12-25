import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { isAdmin } from '../../../shared/session.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { siteViews, isEasy, baseLanguage, pageTitle, publicPath } from '../../../shared/utils/views.js';
import store from '../../../store/Store.js';
import { loadInFooter, loadLinkedFrom } from '../control/PageControl.js';
import { openPageList, runPageAction } from '../control/PagesRequests.js';
import { asksNotOnline, linkingPages, listAddress, listedPages, pageStatus, viewState } from '../entity/PageList.js';
import { filterChosen, pageListSaid } from '../entity/PageListSlice.js';
import './NewPageDialog.js';
import './SiteTemplates.js';
import './SiteLaunch.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { quoted } from '../../../shared/utils/quoted.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { PAGE_STATUS, PAGE_TYPE } from '../../../shared/contracts.js';
import { loadReviewOverview } from '../../review/control/ReviewRequests.js';
import { isWaiting, mayChangeLive, waitingForMe } from '../../review/entity/ReviewSlice.js';

/** The badge of a language view in the list, by its state (PageList.viewState). */
const VIEW_BADGES = { published: 'pf-badge--success', missing: 'pf-badge--warning', notPublished: '' };

/**
 * Page list: all pages and posts with their language views, status and actions. The pages are in the store (pages slice),
 * what the list says in its own (entity/PageListSlice.js); only whether the dialog for a new page is open stays here.
 */
class PagesPage extends BaseElement {
    extractState(state) {
        return { ...state.pageList, pages: state.pages.list, site: state.site.site, homePageId: state.site.homePageId,
            review: state.review.overview };
    }

    connectedCallback() {
        super.connectedCallback();
        // from the red number at "Seiten": only the pages not (completely) online
        store.dispatch(filterChosen(asksNotOnline(location.search)));
        store.dispatch(openPageList());
        store.dispatch(loadReviewOverview());
    }

    _run(action, page) {
        store.dispatch(runPageAction({ action, id: page.id, title: this._title(page) }));
    }

    _say(key, values) {
        store.dispatch(pageListSaid({ key, values }));
    }

    _creating(creating) {
        this._dialogOpen = creating;
        this.triggerViewUpdate();
    }

    async _delete(page) {
        // buttons and links on other pages that lead here fall away — say which pages, so they can be changed first
        // without the answer the question is asked all the same, only without the pages that link here
        const [linkedFrom, inFooter] = await Promise.all([loadLinkedFrom(page.id).catch(() => []), loadInFooter(page.id).catch(() => false)]);
        const linking = linkingPages(linkedFrom, this.state.pages).map(candidate => quoted(this._title(candidate), get));
        if (inFooter) {
            linking.push(get('pages.delete.footer'));
        }
        const text = get('pages.delete.text', { title: this._title(page) });
        const confirmed = await confirmDialog({
            title: get('pages.delete.title'),
            text: linking.length ? `${text} ${get('pages.delete.linked', { pages: linking.join(', ') })}` : text,
            confirmLabel: get('pages.delete.confirm'),
            danger: true,
        });
        if (confirmed) {
            this._run('delete', page);
        }
    }

    /** The new page is in the list (createPage loaded it again); the dialog closes. */
    _created(page) {
        this._dialogOpen = false;
        this._say('pages.new.done', { title: this._title(page) });
    }

    _title(page) {
        return pageTitle(page, this.state.site?.defaultLanguage ?? 'de');
    }

    _viewLabel(view) {
        const language = baseLanguage(view).toUpperCase();
        return isEasy(view) ? `${language} ${get('views.easy')}` : language;
    }

    _status(page) {
        const status = pageStatus(page);
        switch (status) {
            case 'draft':
                return html`<span class="pf-badge">${get('pages.status.draft')}</span>`;
            case 'changed':
                return html`<span class="pf-badge pf-badge--warning">${get('pages.status.changed')}</span>`;
            case 'published':
                return html`<span class="pf-badge pf-badge--success">${get('pages.status.published')}</span>`;
        }
    }

    _views(page) {
        const views = siteViews(this.state.site).filter(view => page.views?.[view]);
        return html`
            <ul class="cayu-views" role="list">
                ${views.map(view => {
                    const { kind, missing } = viewState(page.views[view]);
                    const text = get(`views.${kind}`, { count: missing });
                    return html`
                        <li class="pf-badge ${VIEW_BADGES[kind]}" title="${text}">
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
        const mayChangeWebsite = mayChangeLive(this.state.review);
        const { running } = this.state;
        return html`
            <tr>
                <td>
                    <div class="cayu-page-title-cell">
                        <span><a class="cayu-page-link" href="/admin/pages/${page.id}">${title}</a>
                            ${page.id === this.state.homePageId ? html`<span class="pf-badge">${get('pages.home')}</span>` : ''}
                            ${page.type === PAGE_TYPE.POST ? html`<span class="pf-badge">${get(`pages.type.${PAGE_TYPE.POST}`)}</span>` : ''}
                            ${isWaiting(this.state.review, page.id) ? html`<span class="pf-badge pf-badge--warning">${get('review.waitingBadge')}</span>` : ''}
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
                        ${mayChangeWebsite ? html`
                            <button class="pf-icon-btn" ?disabled="${running}" aria-label="${get('pages.actions.publish', { title })}"
                                title="${get('pages.actions.publishShort')}"
                                @click="${() => this._run('publish', page)}">
                                ${icon('send')}
                            </button>` : ''}
                        ${published && mayChangeWebsite ? html`
                            <button class="pf-icon-btn" ?disabled="${running}" aria-label="${get('pages.actions.unpublish', { title })}"
                                title="${get('pages.actions.unpublishShort')}"
                                @click="${() => this._run('unpublish', page)}">
                                ${icon('arrow-back-up')}
                            </button>` : ''}
                        ${!published || mayChangeWebsite ? html`
                            <button class="pf-icon-btn pf-icon-btn--danger" ?disabled="${running}" aria-label="${get('pages.actions.delete', { title })}"
                                title="${get('pages.actions.deleteShort')}"
                                @click="${() => this._delete(page)}">
                                ${icon('trash')}
                            </button>` : ''}
                    </div>
                </td>
            </tr>
        `;
    }

    /** The router has set the address: the red number at "Seiten" leads here with ?filter=not-online. */
    onAfterEnter(routerLocation) {
        const search = routerLocation?.search ?? location.search;
        store.dispatch(filterChosen(asksNotOnline(search)));
    }

    /** All pages, or only those not (completely) online — kept in the address, so the red number leads here. */
    _filter(notOnlineOnly) {
        history.replaceState(null, '', listAddress(notOnlineOnly));
        store.dispatch(filterChosen(notOnlineOnly));
    }

    view() {
        const { loading, message, error, site, notOnlineOnly } = this.state;
        const { shown: pages, notOnline } = listedPages(this.state.pages, notOnlineOnly);
        const creating = this._dialogOpen;
        return html`
            <div class="pf-page">
                ${pageHeader(get('pages.title'), get('pages.subtitle'), html`
                    <button class="pf-btn pf-btn--filled" @click="${() => this._creating(true)}">
                        ${icon('plus')} ${get('pages.new.button')}
                    </button>`)}

                <div aria-live="polite">
                    <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                </div>
                ${errorBanner(infoText(error))}
                ${waitingForMe(this.state.review) ? html`
                    <p class="pf-banner pf-banner--info">${get('review.waitingCount', { count: waitingForMe(this.state.review) })}</p>` : ''}

                ${isAdmin() ? html`
                    <cayu-site-launch></cayu-site-launch>` : ''}
                ${!loading && pages.length === 0 && isAdmin() ? html`
                    <cayu-site-templates></cayu-site-templates>` : ''}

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
                    @cancel="${() => this._creating(false)}"
                    @page-created="${(event) => this._created(event.detail)}">
                </cayu-new-page-dialog>` : ''}

        `;
    }
}

customElements.define('cayu-pages-page', PagesPage);
