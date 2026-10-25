import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { get as apiGet } from '../../../shared/services/Action.js';
import { formatDateTime } from '../../../shared/utils/dates.js';

const PAGE_SIZE = 100;

/**
 * The log: who changed what and when — newest first, older entries on request. Admins only.
 */
class AuditPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, events: [], more: false, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _load() {
        const before = this.state.events.at(-1)?.id;
        this._set({ loading: true });
        try {
            const { data } = await apiGet(before ? `/api/admin/audit?before=${encodeURIComponent(before)}` : '/api/admin/audit');
            this._set({ loading: false, events: [...this.state.events, ...data], more: data.length === PAGE_SIZE, error: null });
        } catch {
            this._set({ loading: false, error: get('errors.load') });
        }
    }

    /** "Seite „Kontakt“" — the name at the time, for menus and settings their own name. */
    _subject(event) {
        const type = get(`audit.types.${event.entityType}`);
        const known = !type.startsWith('[');
        if (event.entityType === 'Menu' || event.entityType === 'SiteSetting') {
            return get(`audit.names.${event.entityId}`);
        }
        const name = event.label ?? event.entityId;
        return known ? `${type} „${name}“` : `${event.entityType} „${name}“`;
    }

    _person(event) {
        if (event.userName) {
            return event.userName;
        }
        return get(event.userId ? 'audit.removedPerson' : 'audit.system');
    }

    view() {
        const { loading, events, more, error } = this.state;
        return html`
            <div class="pf-page">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('audit.title')}</h1>
                        <p class="pf-page__subtitle">${get('audit.subtitle')}</p>
                    </div>
                </div>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}

                <section class="pf-card pf-table-card" aria-labelledby="cayu-audit-list">
                    <div class="pf-table-wrap">
                        <table class="pf-table">
                            <caption class="pf-visually-hidden" id="cayu-audit-list">${get('audit.title')}</caption>
                            <thead>
                                <tr>
                                    <th scope="col">${get('audit.col.time')}</th>
                                    <th scope="col">${get('audit.col.person')}</th>
                                    <th scope="col">${get('audit.col.what')}</th>
                                </tr>
                            </thead>
                            <tbody>
                                ${events.map(event => html`
                                    <tr>
                                        <td><time datetime="${event.occurredAt}">${formatDateTime(event.occurredAt)}</time></td>
                                        <td>${this._person(event)}</td>
                                        <td>${this._subject(event)} – ${get(`audit.actions.${event.action}`)}</td>
                                    </tr>`)}
                                ${!loading && events.length === 0 ? html`<tr><td class="pf-table-center" colspan="3">${get('audit.empty')}</td></tr>` : ''}
                                ${loading ? html`<tr><td class="pf-table-center" colspan="3"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></td></tr>` : ''}
                            </tbody>
                        </table>
                    </div>
                </section>
                ${more && !loading ? html`
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._load()}">${get('audit.older')}</button>
                    </div>` : ''}
            </div>
        `;
    }
}

customElements.define('cayu-audit-page', AuditPage);
