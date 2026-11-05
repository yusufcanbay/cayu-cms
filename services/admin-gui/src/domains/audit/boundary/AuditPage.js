import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { get as apiGet } from '../../../shared/services/Action.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { AUDIT_ACTION, AUDIT_ENTITY } from '../../../shared/contracts.js';
import '../../../shared/components/Table/CayuTable.js';

const AUDIT = '/api/admin/audit';
/** The columns sorted by the server (the "what" is made here from the texts and cannot be sorted there). */
const TIME = 'time';
const PERSON = 'person';

/**
 * The log: who changed what and when — searched by name or person, filtered by kind and action, sorted, page by
 * page. The page and the number of entries come apart: in a long log counting takes longer, the page shows at once.
 * Admins only.
 */
class AuditPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, counting: true, events: [], total: 0, page: 0, size: 20, sort: TIME, dir: 'desc',
            q: '', type: '', action: '', error: null };
        // answers of an older request (the filter changed meanwhile) are dropped — the page and the number each by their own
        this._request = 0;
        this._countRequest = 0;
    }

    connectedCallback() {
        super.connectedCallback();
        this._load(true);
    }

    /** The page, and the number of entries again when the filters changed (sorting and pages do not change it). */
    async _load(recount) {
        const request = ++this._request;
        const { q, type, action, sort, dir, page, size } = this.state;
        const filters = new URLSearchParams({ q });
        if (type) {
            filters.set('type', type);
        }
        if (action) {
            filters.set('action', action);
        }
        const query = new URLSearchParams(filters);
        Object.entries({ sort, dir, page, size }).forEach(([name, value]) => query.set(name, value));
        this._set({ loading: true, counting: recount || this.state.counting, error: null });
        if (recount) {
            this._count(filters);
        }
        try {
            const { data } = await apiGet(`${AUDIT}?${query}`);
            if (request === this._request) {
                this._set({ loading: false, events: data });
            }
        } catch {
            if (request === this._request) {
                this._set({ loading: false, error: get('errors.load') });
            }
        }
    }

    async _count(filters) {
        const request = ++this._countRequest;
        try {
            const { data } = await apiGet(`${AUDIT}/count?${filters}`);
            if (request === this._countRequest) {
                this._set({ counting: false, total: data });
            }
        } catch {
            if (request === this._countRequest) {
                this._set({ counting: false, error: get('errors.load') });
            }
        }
    }

    _change(changes, recount) {
        this._set({ ...changes, page: changes.page ?? 0 });
        this._load(recount);
    }

    /** "Seite „Kontakt“" — the name at the time, for menus and settings their own name. */
    _subject(event) {
        const type = get(`audit.types.${event.entityType}`);
        const known = !type.startsWith('[');
        if (event.entityType === AUDIT_ENTITY.MENU || event.entityType === AUDIT_ENTITY.SITE_SETTING) {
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

    _columns() {
        return [
            { key: TIME, label: get('audit.col.time'), sortable: true,
                render: event => html`<time datetime="${event.occurredAt}">${formatDateTime(event.occurredAt)}</time>` },
            { key: PERSON, label: get('audit.col.person'), sortable: true, render: event => this._person(event) },
            { key: 'what', label: get('audit.col.what'), render: event => `${this._subject(event)} – ${get(`audit.actions.${event.action}`)}` },
        ];
    }

    afterViewUpdate() {
        const table = this.querySelector('cayu-table');
        if (!table) {
            return;
        }
        const { events, total, counting, loading, page, size, sort, dir } = this.state;
        table.setAll({ columns: this._columns(), items: events, total, counting, loading, page, size, sortField: sort, sortDir: dir,
            searchable: true, emptyKey: 'audit.empty', clickable: false, toolbar: this._filters() });
    }

    /** Beside the search: kind and action. */
    _filters() {
        return html`
            ${this._filter('type', get('audit.filter.type'), Object.values(AUDIT_ENTITY), 'audit.types')}
            ${this._filter('action', get('audit.filter.action'), Object.values(AUDIT_ACTION), 'audit.actions')}`;
    }

    _filter(name, label, values, texts) {
        const id = `cayu-audit-${name}`;
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${label}</label>
                <select class="pf-input pf-input--select" id="${id}" @change="${(event) => this._change({ [name]: event.target.value }, true)}">
                    <option value="" ?selected="${!this.state[name]}">${get('audit.filter.all')}</option>
                    ${values.map(value => html`<option value="${value}" ?selected="${this.state[name] === value}">${get(`${texts}.${value}`)}</option>`)}
                </select>
            </div>`;
    }

    view() {
        return html`
            <div class="pf-page">
                ${pageHeader(get('audit.title'), get('audit.subtitle'))}
                ${errorBanner(this.state.error)}
                <section class="pf-card pf-table-card" aria-label="${get('audit.title')}"
                    @sort-change="${(event) => this._change({ sort: event.detail.field, dir: event.detail.dir }, false)}"
                    @filter-change="${(event) => this._change({ q: event.detail.query }, true)}"
                    @page-change="${(event) => this._change({ page: event.detail.page }, false)}"
                    @size-change="${(event) => this._change({ size: event.detail.size }, false)}">
                    <cayu-table></cayu-table>
                </section>
            </div>
        `;
    }
}

customElements.define('cayu-audit-page', AuditPage);
