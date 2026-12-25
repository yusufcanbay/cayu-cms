import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import store from '../../../store/Store.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { siteViews } from '../../../shared/utils/views.js';
import { REGISTRATION_STATUS } from '../../../shared/contracts.js';
import { loadRegistrationDetails, loadRegistrations, removeRegistration } from '../control/RegistrationsRequests.js';
import { csvName, isFull, mostTaken, titleIn, toCsv, waitingPlaces } from '../entity/RegistrationModel.js';
import { registrationsOpened } from '../entity/RegistrationsSlice.js';

/** Title of the opened date: where the focus goes when it opens. */
const TITLE = '#cayu-registrations-title';

/** Days as the admin's language writes them: "Di., 4. Mai 2030". */
const dayLabel = (day) => new Intl.DateTimeFormat(document.documentElement.lang || 'de', { weekday: 'short', day: 'numeric', month: 'long', year: 'numeric',
    timeZone: 'UTC' }).format(new Date(`${day}T00:00:00Z`));

/**
 * Who signed up (ticket #31): every date with registration and how full it is, a date opened shows its people — sign somebody off, all as CSV.
 * Only the dates the person may change. The state lives in the store (entity/RegistrationsSlice.js), the requests in control/RegistrationsRequests.js.
 */
class RegistrationsPage extends BaseElement {
    extractState(state) {
        return { ...state.registrations, site: state.site.site };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(registrationsOpened(null));
        store.dispatch(loadRegistrations());
    }

    /** Another view is drawn: its place for the focus (selector) gets it as soon as it is there — the details are loaded first. */
    _focusOnceDrawn(selector) {
        this._focusNext = selector;
        this.triggerViewUpdate();
    }

    afterViewUpdate() {
        const target = this._focusNext ? this.querySelector(this._focusNext) : null;
        if (target) {
            this._focusNext = null;
            target.focus();
        }
    }

    _view() {
        return siteViews(this.state.site)[0];
    }

    _open(event) {
        store.dispatch(registrationsOpened(event.eventId));
        store.dispatch(loadRegistrationDetails(event.eventId));
        this._focusOnceDrawn(TITLE);
    }

    /** Back to the dates: to the button of the one looked at. */
    _back() {
        const { openId } = this.state;
        store.dispatch(registrationsOpened(null));
        this._focusOnceDrawn(`[data-event="${openId}"]`);
    }

    async _remove(entry) {
        if (!await confirmDialog({ title: get('registrations.removeTitle'), text: get('registrations.removeText', { name: entry.name }),
            confirmLabel: get('registrations.remove'), danger: true })) {
            return;
        }
        const removed = await store.dispatch(removeRegistration({ eventId: this.state.openId, id: entry.id, name: entry.name }));
        // the row with the focused button goes
        if (!removed.error) {
            this._focusOnceDrawn(TITLE);
        }
    }

    _download() {
        const { details } = this.state;
        const csv = toCsv(details, { header: ['name', 'email', 'persons', 'days', 'status', 'created'].map(column => get(`registrations.col.${column}`)),
            allDays: get('registrations.allDays'), states: Object.fromEntries(Object.values(REGISTRATION_STATUS).map(status => [status, get(`registrations.status.${status}`)])),
            day: dayLabel, time: formatDateTime });
        const link = document.createElement('a');
        link.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
        link.download = csvName(get('registrations.fileName'), details.event);
        link.click();
        URL.revokeObjectURL(link.href);
    }

    /** "8 von 20" — a series: on its fullest day. */
    _taken(event) {
        const text = get('registrations.taken', { taken: mostTaken(event), places: event.places });
        return html`<span class="pf-badge${isFull(event) ? ' pf-badge--warning' : ''}">${text}</span>${isFull(event) ? html` ${get('registrations.full')}` : ''}`;
    }

    _overview() {
        const { list } = this.state;
        if (!list.length) {
            return html`<p class="pf-hint">${get('registrations.none')}</p>`;
        }
        const view = this._view();
        return html`
            <section class="pf-card pf-table-card" aria-labelledby="cayu-registrations-dates">
                <div class="pf-table-wrap">
                    <table class="pf-table">
                        <caption class="pf-section__title cayu-events-caption" id="cayu-registrations-dates">${get('registrations.dates')}</caption>
                        <thead>
                            <tr>
                                <th scope="col">${get('registrations.col.date')}</th>
                                <th scope="col">${get('registrations.col.title')}</th>
                                <th scope="col">${get('registrations.col.places')}</th>
                                <th scope="col">${get('registrations.col.signedUp')}</th>
                                <th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>
                            </tr>
                        </thead>
                        <tbody>${list.map(event => html`
                            <tr>
                                <td>${dayLabel(event.startDate)}${event.endDate !== event.startDate ? html` – ${dayLabel(event.endDate)}` : ''}</td>
                                <td>${titleIn(event, view)}</td>
                                <td>${this._taken(event)}</td>
                                <td>${get('registrations.count', { count: event.confirmed })}${event.pending
                                    ? html` <span class="pf-hint pf-hint--small">${get('registrations.pending', { count: event.pending })}</span>` : ''}${event.waiting
                                    ? html` <span class="pf-hint pf-hint--small">${get('registrations.waiting', { count: event.waiting })}</span>` : ''}</td>
                                <td>
                                    <button type="button" class="pf-btn pf-btn--outlined" data-event="${event.eventId}" @click="${() => this._open(event)}"
                                        aria-label="${get('registrations.showOf', { title: titleIn(event, view) })}">${icon('users')} ${get('registrations.show')}</button>
                                </td>
                            </tr>`)}
                        </tbody>
                    </table>
                </div>
            </section>`;
    }

    _details() {
        const { details, loadingDetails } = this.state;
        if (!details) {
            return loadingDetails ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>` : '';
        }
        const { event, registrations } = details;
        const title = titleIn(event, this._view());
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-registrations-title">
                <h2 class="pf-section__title" id="cayu-registrations-title" tabindex="-1">${title}</h2>
                <p>${this._taken(event)}</p>
                ${event.days.length > 1 ? html`
                    <ul class="cayu-registrations__days">
                        ${event.days.map(day => html`<li>${dayLabel(day.day)}: ${get('registrations.taken', { taken: day.taken, places: event.places })}</li>`)}
                    </ul>` : ''}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--text" @click="${() => this._back()}">${icon('arrow-left')} ${get('registrations.back')}</button>
                    ${registrations.length ? html`
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._download()}">${icon('download')} ${get('registrations.csv')}</button>` : ''}
                </div>
            </section>
            ${registrations.length ? this._people(registrations) : html`<p class="pf-hint">${get('registrations.nobody')}</p>`}`;
    }

    /** The state of one who signed up — on the waiting list with their place. */
    _status(entry, places) {
        if (entry.status === REGISTRATION_STATUS.WAITING) {
            return get('registrations.waitingPlace', { place: places[entry.id] });
        }
        return get(`registrations.status.${entry.status}`);
    }

    _people(registrations) {
        const places = waitingPlaces(registrations, REGISTRATION_STATUS.WAITING);
        return html`
            <section class="pf-card pf-table-card" aria-labelledby="cayu-registrations-people">
                <div class="pf-table-wrap">
                    <table class="pf-table">
                        <caption class="pf-section__title cayu-events-caption" id="cayu-registrations-people">${get('registrations.people')}</caption>
                        <thead>
                            <tr>
                                ${['name', 'email', 'persons', 'days', 'status', 'created'].map(column => html`<th scope="col">${get(`registrations.col.${column}`)}</th>`)}
                                <th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>
                            </tr>
                        </thead>
                        <tbody>${registrations.map(entry => html`
                            <tr>
                                <td>${entry.name}</td>
                                <td><a href="mailto:${entry.email}">${entry.email}</a></td>
                                <td>${entry.persons}</td>
                                <td>${entry.days.length ? entry.days.map(dayLabel).join(', ') : get('registrations.allDays')}</td>
                                <td><span class="pf-badge${entry.status === REGISTRATION_STATUS.CONFIRMED ? ' pf-badge--success' : ''}">${this._status(entry, places)}</span></td>
                                <td><time datetime="${entry.dateCreated}">${formatDateTime(entry.dateCreated)}</time></td>
                                <td>
                                    <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => this._remove(entry)}"
                                        aria-label="${get('registrations.removeOf', { name: entry.name })}">${icon('trash')}</button>
                                </td>
                            </tr>`)}
                        </tbody>
                    </table>
                </div>
            </section>`;
    }

    view() {
        const { loading, openId, message, error } = this.state;
        return html`
            <div class="pf-page">
                ${pageHeader(get('registrations.title'), get('registrations.subtitle'))}
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>` : ''}
                ${!loading && openId ? this._details() : ''}
                ${!loading && !openId ? this._overview() : ''}
            </div>`;
    }
}

customElements.define('cayu-registrations-page', RegistrationsPage);
