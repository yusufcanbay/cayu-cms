import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import store from '../../../store/Store.js';
import { openStatement, saveStatementDraft } from '../control/AccessibilityRequests.js';
import { fullBlocked, statementDue } from '../entity/AccessibilityModel.js';
import { barrierAdded, barrierChanged, barrierRemoved, statementChanged } from '../entity/StatementSlice.js';
import { STATEMENT_STATUS } from '../../../shared/contracts.js';

const STATUSES = Object.values(STATEMENT_STATUS);
/** Each field of a further barrier with its longest text (core: BarrierDto). */
const BARRIER_FIELDS = [['title', 120], ['description', 1000], ['measure', 500], ['schedule', 200], ['alternative', 500]];
/** Fields longer than this get a box of several lines. */
const ONE_LINE_MAX = 200;
/** Lines of such a box. */
const BARRIER_ROWS = 2;
/** The longest organisation or contact person, phone and email address (core: StatementDto; email: RFC 5321). */
const NAME_MAX = 200;
const PHONE_MAX = 30;
const EMAIL_MAX = 254;

/**
 * The accessibility statement (admins): what CaYu cannot know — who is responsible, how accessible, further barriers.
 * Saving makes the page as a draft; the person responsible checks and publishes it. The law and the complaints body of
 * a public body are written on the page itself — they stay there when the statement is brought up to date. The draft
 * lives in the store (entity/StatementSlice.js).
 */
class StatementSection extends BaseElement {
    extractState(state) {
        return { ...state.statement, form: state.statement.draft };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openStatement());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveStatementDraft());
    }

    _change(name, value) {
        store.dispatch(statementChanged({ [name]: value }));
    }

    _changeBarrier(index, name, value) {
        store.dispatch(barrierChanged({ index, changes: { [name]: value } }));
    }

    view() {
        const { loading, form, error } = this.state;
        if (loading) {
            return spinner();
        }
        if (!form) {
            return errorBanner(infoText(error));
        }
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-statement-title">
                <h2 class="pf-section__title" id="cayu-statement-title">${get('accessibility.statement.title')}</h2>
                <p class="pf-hint">${get('accessibility.statement.intro')}</p>
                ${form.reviewed ? html`<p>${get('accessibility.statement.dates', { created: this._date(form.created), reviewed: this._date(form.reviewed) })}</p>` : ''}
                ${statementDue(form.reviewed) ? html`<p class="pf-banner pf-banner--warning" role="status">${get('accessibility.statement.due')}</p>` : ''}
                <form class="cayu-statement" @submit="${(event) => this._save(event)}" novalidate>
                    <p class="pf-banner pf-banner--info">${get('accessibility.statement.ownTexts')}</p>
                    ${this._input('organisation', NAME_MAX, 'organisation', get('accessibility.statement.organisationHint'))}
                    ${this._choices('status', STATUSES, 'statuses', get('accessibility.statement.statusHint'))}
                    <fieldset class="cayu-statement__group">
                        <legend class="pf-field__label">${get('accessibility.statement.contactName')}</legend>
                        <p class="pf-hint" id="cayu-statement-contact-hint">${get('accessibility.statement.contactHint')}</p>
                        ${this._input('contactName', NAME_MAX, 'contactName')}
                        ${this._input('phone', PHONE_MAX, 'phone', null, 'tel')}
                        ${this._input('email', EMAIL_MAX, 'email', null, 'email')}
                    </fieldset>
                    ${this._automatic()}
                    ${this._own()}
                    ${errorBanner(infoText(this.state.error))}
                    ${this.state.written ? html`
                        <p class="pf-banner pf-banner--success" role="status">${get('accessibility.statement.written')}
                            <a href="/admin/pages/${this.state.written}">${get('accessibility.statement.open')}</a></p>` : ''}
                    <div class="pf-page__footer-actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${this.state.saving}">
                            ${get(form.pageId ? 'accessibility.statement.update' : 'accessibility.statement.create')}</button>
                    </div>
                </form>
            </section>`;
    }

    _choices(name, values, texts, hint = null) {
        const { form, automatic } = this.state;
        const known = fullBlocked(automatic, form.barriers);
        const hintId = hint ? `cayu-statement-${name}-hint` : null;
        return html`
            <fieldset class="cayu-statement__group" aria-describedby="${hintId ?? ''}">
                <legend class="pf-field__label">${get(`accessibility.statement.${name}`)}</legend>
                ${hint ? html`<p class="pf-hint" id="${hintId}">${hint}</p>` : ''}
                <div class="pf-chip-set">
                    ${values.map((value) => {
                        const blocked = name === 'status' && value === STATEMENT_STATUS.FULL && known;
                        return html`
                            <label class="pf-chip ${form[name] === value ? 'pf-chip--selected' : ''} ${blocked ? 'cayu-statement__blocked' : ''}">
                                <input class="pf-visually-hidden" type="radio" name="cayu-statement-${name}" .value="${value}"
                                    .checked="${form[name] === value}" ?disabled="${blocked}" @change="${() => this._change(name, value)}">
                                ${get(`accessibility.statement.${texts}.${value}`)}
                            </label>`;
                    })}
                </div>
            </fieldset>`;
    }

    _input(name, max, label, hint = null, type = 'text') {
        const id = `cayu-statement-${name}`;
        const described = [hint ? `${id}-hint` : '', ['phone', 'email', 'contactName'].includes(name) ? 'cayu-statement-contact-hint' : '']
            .filter(Boolean).join(' ');
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${get(`accessibility.statement.${label}`)}</label>
                ${hint ? html`<span class="pf-hint" id="${id}-hint">${hint}</span>` : ''}
                <input class="pf-input" id="${id}" type="${type}" maxlength="${max}" aria-describedby="${described}"
                    autocomplete="${type === 'email' ? 'email' : type === 'tel' ? 'tel' : 'off'}"
                    .value="${this.state.form[name] ?? ''}" @input="${(event) => this._change(name, event.target.value)}">
            </div>`;
    }

    _automatic() {
        const { automatic } = this.state;
        return html`
            <div class="cayu-statement__group">
                <h3 class="cayu-hints__view">${get('accessibility.statement.automatic')}</h3>
                ${automatic.length === 0 ? html`<p>${get('accessibility.statement.automaticNone')}</p>` : html`
                    <p class="pf-hint">${get('accessibility.statement.automaticHint')}</p>
                    <ul class="cayu-hints">
                        ${automatic.map(barrier => html`
                            <li class="cayu-hints__item"><div class="cayu-hints__text">
                                <p class="cayu-hints__title">${barrier.title}</p>
                                <p class="cayu-hints__why">${barrier.description}</p>
                            </div></li>`)}
                    </ul>`}
            </div>`;
    }

    _own() {
        const { barriers } = this.state.form;
        return html`
            <div class="cayu-statement__group">
                <h3 class="cayu-hints__view">${get('accessibility.statement.own')}</h3>
                <p class="pf-hint">${get('accessibility.statement.ownHint')}</p>
                ${barriers.map((barrier, index) => html`
                    <fieldset class="cayu-statement__barrier">
                        <legend class="pf-field__label">${get('accessibility.statement.barrier', { number: index + 1 })}</legend>
                        ${BARRIER_FIELDS.map(([name, max]) => {
                            const id = `cayu-statement-barrier-${index}-${name}`;
                            const label = get(`accessibility.statement.${name === 'title' ? 'barrierTitle' : name}`);
                            return html`
                                <div class="pf-field">
                                    <label class="pf-field__label" for="${id}">${label}</label>
                                    ${max > ONE_LINE_MAX
                                        ? html`<textarea class="pf-input pf-input--textarea" id="${id}" rows="${BARRIER_ROWS}" maxlength="${max}"
                                            .value="${barrier[name] ?? ''}" @input="${(event) => this._changeBarrier(index, name, event.target.value)}"></textarea>`
                                        : html`<input class="pf-input" id="${id}" maxlength="${max}" .value="${barrier[name] ?? ''}"
                                            @input="${(event) => this._changeBarrier(index, name, event.target.value)}">`}
                                </div>`;
                        })}
                        <button type="button" class="pf-btn pf-btn--text pf-btn--danger"
                            @click="${() => store.dispatch(barrierRemoved(index))}">
                            ${get('accessibility.statement.remove', { number: index + 1 })}</button>
                    </fieldset>`)}
                <button type="button" class="pf-btn pf-btn--tonal"
                    @click="${() => store.dispatch(barrierAdded())}">
                    ${get('accessibility.statement.add')}</button>
            </div>`;
    }

    _date(iso) {
        return new Intl.DateTimeFormat(document.documentElement.lang || 'de', { dateStyle: 'long' }).format(new Date(iso));
    }
}

customElements.define('cayu-statement', StatementSection);
