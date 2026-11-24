import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { AUDIT_ACTION, AUDIT_ENTITY } from '../../../shared/contracts.js';
import { PERSON, TIME } from '../entity/AuditSlice.js';
import { auditPerson, auditSubject } from '../entity/AuditEvents.js';
import { changeAuditView, openAudit } from '../control/AuditControl.js';
import '../../../shared/components/Table/CayuTable.js';
import '../../../shared/components/Field/CayuSelect.js';

/**
 * The log: who changed what and when, searched by name or person, filtered by kind and action, sorted, page by
 * page. The page and the number of entries come apart: in a long log counting takes longer, the page shows at once.
 * Admins only. The state lives in the store (entity/AuditSlice.js), the requests in control/AuditControl.js.
 */
class AuditPage extends BaseElement {
    extractState(state) {
        return state.audit;
    }

    connectedCallback() {
        super.connectedCallback();
        openAudit();
    }

    _columns() {
        return [
            { key: TIME, label: get('audit.col.time'), sortable: true,
                render: event => html`<time datetime="${event.occurredAt}">${formatDateTime(event.occurredAt)}</time>` },
            { key: PERSON, label: get('audit.col.person'), sortable: true, render: event => auditPerson(event, get) },
            { key: 'what', label: get('audit.col.what'), render: event => `${auditSubject(event, get)} – ${get(`audit.actions.${event.action}`)}` },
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
        const all = { value: '', label: get('audit.filter.all') };
        const options = [all, ...values.map(value => ({ value, label: get(`${texts}.${value}`) }))];
        return html`
            <cayu-select control-id="cayu-audit-${name}" .label="${label}" .value="${this.state[name]}" .options="${options}"
                @field-change="${(event) => changeAuditView({ [name]: event.detail.value }, true)}"></cayu-select>`;
    }

    view() {
        const { error } = this.state;
        let errorText = null;
        if (error) {
            errorText = get(error);
        }
        return html`
            <div class="pf-page">
                ${pageHeader(get('audit.title'), get('audit.subtitle'))}
                ${errorBanner(errorText)}
                <section class="pf-card pf-table-card" aria-label="${get('audit.title')}"
                    @sort-change="${(event) => changeAuditView({ sort: event.detail.field, dir: event.detail.dir }, false)}"
                    @filter-change="${(event) => changeAuditView({ q: event.detail.query }, true)}"
                    @page-change="${(event) => changeAuditView({ page: event.detail.page }, false)}"
                    @size-change="${(event) => changeAuditView({ size: event.detail.size }, false)}">
                    <cayu-table></cayu-table>
                </section>
            </div>
        `;
    }
}

customElements.define('cayu-audit-page', AuditPage);
