import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import store from '../../../store/Store.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { promptDialog } from '../../../shared/components/PromptDialog.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { siteViews } from '../../../shared/utils/views.js';
import { EVENT_STATUS } from '../../../shared/contracts.js';
import './EventDialog.js';
import { openRegistrationSettings } from '../../registrations/control/RegistrationSettingsRequests.js';
import { createCategory, loadEvents, removeCategory, removeEvent, renameCategory } from '../control/EventsRequests.js';
import { categoryName, splitByToday, titleOf, todayOf, whenLabel } from '../entity/EventModel.js';
import { eventDialogOpened, eventsPageOpened } from '../entity/EventsSlice.js';

/**
 * The dates of the calendar (ticket #32): the coming ones, then those over; new and changed in a dialog. The categories above — changed only by people
 * who may change every date. The state lives in the store (entity/EventsSlice.js), the requests in control/EventsRequests.js.
 */
class EventsPage extends BaseElement {
    extractState(state) {
        return { ...state.events, site: state.site.site };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(eventsPageOpened());
        store.dispatch(loadEvents());
        // the dialog warns at a date with registration when no privacy page is chosen
        store.dispatch(openRegistrationSettings());
    }

    /** The first view of the website: names and titles are shown and typed in it. */
    _view() {
        return siteViews(this.state.site)[0];
    }

    _open(event) {
        store.dispatch(eventDialogOpened({ event, views: siteViews(this.state.site), day: todayOf(new Date()) }));
    }

    async _remove(event) {
        const title = titleOf(event, this._view());
        if (!await confirmDialog({ title: get('events.removeTitle'), text: get('events.removeText', { title }), confirmLabel: get('events.remove'), danger: true })) {
            return;
        }
        store.dispatch(removeEvent({ id: event.id, title }));
    }

    async _newCategory() {
        const name = await promptDialog({ title: get('events.newCategory'), label: get('events.categoryName'), hint: get('events.categoryHint'),
            confirmLabel: get('events.createCategory') });
        if (name) {
            store.dispatch(createCategory({ view: this._view(), name }));
        }
    }

    async _rename(category) {
        const view = this._view();
        const name = await promptDialog({ title: get('events.renameCategory'), label: get('events.categoryName'), value: categoryName(category, view),
            confirmLabel: get('common.save') });
        if (name) {
            store.dispatch(renameCategory({ category, view, name }));
        }
    }

    async _removeCategory(category) {
        const name = categoryName(category, this._view());
        if (!await confirmDialog({ title: get('events.removeCategoryTitle'), text: get('events.removeCategoryText', { name }), confirmLabel: get('events.remove'),
            danger: true })) {
            return;
        }
        store.dispatch(removeCategory({ id: category.id, name }));
    }

    _categories() {
        const { categories, scope } = this.state;
        const view = this._view();
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-event-categories">
                <h2 class="pf-section__title" id="cayu-event-categories">${get('events.categories')}</h2>
                <p class="pf-hint">${get('events.categoriesHint')}</p>
                ${categories.length ? html`
                    <ul class="cayu-event-categories">
                        ${categories.map(category => html`
                            <li class="cayu-event-categories__item">
                                <span>${categoryName(category, view)}</span>
                                <span class="pf-badge">${get('events.count', { count: category.events })}</span>
                                ${scope.all ? html`
                                    <button type="button" class="pf-icon-btn" @click="${() => this._rename(category)}"
                                        aria-label="${get('events.renameOf', { name: categoryName(category, view) })}">${icon('pencil')}</button>
                                    <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => this._removeCategory(category)}"
                                        aria-label="${get('events.removeOf', { name: categoryName(category, view) })}">${icon('trash')}</button>` : ''}
                            </li>`)}
                    </ul>` : html`<p>${get('events.noCategories')}</p>`}
                ${scope.all ? html`
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._newCategory()}">${icon('plus')} ${get('events.newCategory')}</button>
                    </div>` : ''}
            </section>`;
    }

    _row(event, locale) {
        const view = this._view();
        const title = titleOf(event, view);
        const names = this.state.categories.filter(category => event.categories.includes(category.id)).map(category => categoryName(category, view));
        return html`
            <tr>
                <td>${whenLabel(event, locale)}${event.repeat ? html` <span class="pf-badge">${get(`events.repeatEvery.${event.repeat.every}`)}</span>` : ''}</td>
                <td>${title}</td>
                <td>${names.join(', ')}</td>
                <td><span class="pf-badge${event.status === EVENT_STATUS.PUBLISHED ? ' pf-badge--success' : ''}">${get(`events.status.${event.status}`)}</span></td>
                <td>
                    <div class="cayu-row-actions">
                        <button type="button" class="pf-icon-btn" @click="${() => this._open(event)}" aria-label="${get('events.editOf', { title })}">${icon('pencil')}</button>
                        <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => this._remove(event)}"
                            aria-label="${get('events.removeOf', { name: title })}">${icon('trash')}</button>
                    </div>
                </td>
            </tr>`;
    }

    _table(id, caption, events, locale) {
        return html`
            <section class="pf-card pf-table-card" aria-labelledby="${id}">
                <div class="pf-table-wrap">
                    <table class="pf-table">
                        <caption class="pf-section__title cayu-events-caption" id="${id}">${caption}</caption>
                        <thead>
                            <tr>
                                <th scope="col">${get('events.when')}</th>
                                <th scope="col">${get('events.title')}</th>
                                <th scope="col">${get('events.categories')}</th>
                                <th scope="col">${get('events.state')}</th>
                                <th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>
                            </tr>
                        </thead>
                        <tbody>${events.map(event => this._row(event, locale))}</tbody>
                    </table>
                </div>
            </section>`;
    }

    view() {
        const { loading, list, message, error, dialog } = this.state;
        const locale = document.documentElement.lang || 'de';
        const { coming, past } = splitByToday(list, todayOf(new Date()));
        const actions = html`<button type="button" class="pf-btn pf-btn--filled" @click="${() => this._open(null)}">${icon('plus')} ${get('events.new')}</button>`;
        return html`
            <div class="pf-page">
                ${pageHeader(get('events.pageTitle'), get('events.subtitle'), actions)}
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${dialog ? '' : errorBanner(infoText(error))}
                ${loading ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>` : html`
                    ${this._categories()}
                    ${coming.length ? this._table('cayu-events-coming', get('events.coming'), coming, locale) : html`<p class="pf-hint">${get('events.noneComing')}</p>`}
                    ${past.length ? this._table('cayu-events-past', get('events.past'), past, locale) : ''}`}
            </div>
            ${dialog ? html`<cayu-event-dialog></cayu-event-dialog>` : ''}`;
    }
}

customElements.define('cayu-events-page', EventsPage);
