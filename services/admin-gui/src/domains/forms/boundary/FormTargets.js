import { html, nothing, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { authBody } from '../../../shared/components/WebhookAuthField.js';
import { createTarget, deleteTarget, loadTargets, newTargetSecret, saveTarget, testTarget } from '../control/FormControl.js';

/**
 * <cayu-form-targets .formId="…">: more targets of a form besides its own (e.g. "Praxis Nord", "Praxisflow") — one
 * form, several purposes. Each has a mail address and, if wanted, an endpoint (with its own key); a page chooses the
 * target below its form. Saved on their own, apart from the form.
 */
class FormTargets extends HTMLElement {
    constructor() {
        super();
        this._state = { loading: true, targets: [], drafts: {}, busy: null, message: null, error: null, adding: false };
    }

    set formId(id) {
        this._formId = id;
        if (this.isConnected) {
            this._load();
        }
    }

    connectedCallback() {
        this._draw();
        if (this._formId) {
            this._load();
        }
    }

    async _load() {
        try {
            const targets = await loadTargets(this._formId);
            this._set({ loading: false, targets, drafts: Object.fromEntries(targets.map(target => [target.id, this._draft(target)])) });
        } catch {
            this._set({ loading: false, error: get('errors.generic') });
        }
    }

    _draft(target) {
        return { name: target?.name ?? '', recipientEmail: target?.recipientEmail ?? '', webhookUrl: target?.webhookUrl ?? '',
            kind: target?.webhookUrl ? 'webhook' : 'mail', auth: { ...target?.auth, secret: '' } };
    }

    _set(changes) {
        Object.assign(this._state, changes);
        this._draw();
    }

    _errorText(err) {
        const code = errorCode(err);
        const status = err?.response?.data?.details?.status;
        const text = code ? get(`errors.${code}`, { status }) : '';
        return text && !text.startsWith('[') ? text : get('forms.targets.invalid');
    }

    async _run(key, action, done) {
        this._set({ busy: key, message: null, error: null });
        try {
            const result = await action();
            this._set({ busy: null, ...done(result) });
        } catch (err) {
            this._set({ busy: null, error: this._errorText(err) });
        }
    }

    _body(draft) {
        return { name: draft.name.trim(), recipientEmail: draft.recipientEmail.trim(),
            webhookUrl: draft.kind === 'webhook' ? draft.webhookUrl.trim() : null,
            auth: draft.kind === 'webhook' ? authBody(draft.auth) : { kind: 'none' } };
    }

    _replace(saved) {
        const targets = this._state.targets.map(target => target.id === saved.id ? saved : target);
        return { targets, drafts: { ...this._state.drafts, [saved.id]: this._draft(saved) } };
    }

    _save(e, target) {
        e.preventDefault();
        const draft = this._state.drafts[target.id];
        return this._run(target.id, () => saveTarget(this._formId, target.id, this._body(draft)),
            (saved) => ({ ...this._replace(saved), message: get('forms.targets.saved', { name: saved.name }) }));
    }

    _create(e) {
        e.preventDefault();
        const draft = this._state.drafts.new;
        return this._run('new', () => createTarget(this._formId, this._body(draft)), (saved) => ({
            adding: false, targets: [...this._state.targets, saved],
            drafts: { ...this._state.drafts, [saved.id]: this._draft(saved), new: undefined },
            message: get('forms.targets.created', { name: saved.name }) }));
    }

    async _delete(target) {
        const confirmed = await confirmDialog({ title: get('forms.targets.deleteTitle', { name: target.name }),
            text: get('forms.targets.deleteText'), confirmLabel: get('forms.targets.delete'), danger: true });
        if (!confirmed) {
            return;
        }
        await this._run(target.id, () => deleteTarget(this._formId, target.id), () => ({
            targets: this._state.targets.filter(other => other.id !== target.id),
            message: get('forms.targets.deleted', { name: target.name }) }));
    }

    _test(target) {
        return this._run(target.id, () => testTarget(this._formId, target.id),
            (result) => ({ message: get('forms.delivery.tested', { status: result.status }) }));
    }

    _renew(target) {
        return this._run(target.id, () => newTargetSecret(this._formId, target.id),
            (saved) => ({ ...this._replace(saved), message: get('forms.delivery.renewed') }));
    }

    async _copy(target) {
        await navigator.clipboard?.writeText(target.secret);
        this._set({ message: get('forms.delivery.copied') });
    }

    _add() {
        this._set({ adding: true, drafts: { ...this._state.drafts, new: this._draft(null) } });
        this.querySelector('#cayu-ft-new-name')?.focus();
    }

    /** The fields of a target — the same for a new one and a saved one. */
    _fields(key, draft) {
        const change = (field) => (e) => {
            draft[field] = e.target.value;
            this._draw();
        };
        return html`
            <div class="pf-label">
                <label for="cayu-ft-${key}-name">${get('forms.targets.name')}</label>
                <input id="cayu-ft-${key}-name" class="pf-input" required maxlength="100" aria-describedby="cayu-ft-name-hint"
                    .value="${draft.name}" @input="${change('name')}">
            </div>
            <div class="pf-label">
                <label for="cayu-ft-${key}-email">${get('forms.recipient')}</label>
                <input id="cayu-ft-${key}-email" class="pf-input" type="email" required maxlength="254" .value="${draft.recipientEmail}"
                    @input="${change('recipientEmail')}">
            </div>
            <div class="pf-chip-set" role="radiogroup" aria-label="${get('forms.delivery.title')}">
                ${['mail', 'webhook'].map(option => html`
                    <label class="pf-chip cayu-form-delivery__kind ${draft.kind === option ? 'pf-chip--selected' : ''}">
                        <input class="pf-visually-hidden" type="radio" name="cayu-ft-${key}-kind" .value="${option}"
                            .checked="${draft.kind === option}" @change="${() => { draft.kind = option; this._draw(); }}">
                        ${get(`forms.delivery.kinds.${option}`)}
                    </label>`)}
            </div>
            ${draft.kind === 'webhook' ? html`
                <div class="pf-label">
                    <label for="cayu-ft-${key}-url">${get('forms.delivery.url')}</label>
                    <input id="cayu-ft-${key}-url" class="pf-input" type="url" required maxlength="1000" autocomplete="off" placeholder="https://"
                        .value="${draft.webhookUrl}" @input="${change('webhookUrl')}">
                </div>
                <cayu-webhook-auth .key="${`ft-${key}`}" .value="${draft.auth}"
                    @auth-change="${(e) => { draft.auth = e.detail; this._draw(); }}"></cayu-webhook-auth>` : ''}`;
    }

    _target(target) {
        const draft = this._state.drafts[target.id];
        const busy = this._state.busy === target.id;
        const changed = JSON.stringify(this._body(draft)) !== JSON.stringify(this._body(this._draft(target)));
        return html`
            <li class="cayu-form-targets__item">
                <form class="cayu-form-delivery__webhook" aria-label="${target.name}" @submit="${(e) => this._save(e, target)}">
                    ${this._fields(target.id, draft)}
                    <div class="cayu-form-delivery__actions">
                        <button type="submit" class="pf-btn pf-btn--filled pf-btn--small" ?disabled="${busy || !changed}">${get('forms.delivery.apply')}</button>
                        ${target.webhookUrl && !changed ? html`<button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${busy}"
                            @click="${() => this._test(target)}">${get('forms.delivery.test')}</button>` : ''}
                        <button type="button" class="pf-btn pf-btn--text pf-btn--danger pf-btn--small" ?disabled="${busy}"
                            @click="${() => this._delete(target)}">${get('forms.targets.delete')}</button>
                    </div>
                </form>
                ${target.secret && !changed ? html`
                    <div class="pf-label">
                        <label for="cayu-ft-${target.id}-secret">${get('forms.delivery.secret')}</label>
                        <input id="cayu-ft-${target.id}-secret" class="pf-input cayu-form-delivery__secret" readonly .value="${target.secret}">
                        <div class="cayu-form-delivery__actions">
                            <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._copy(target)}">${get('forms.delivery.copy')}</button>
                            <button type="button" class="pf-btn pf-btn--text pf-btn--small" ?disabled="${busy}"
                                @click="${() => this._renew(target)}">${get('forms.delivery.renew')}</button>
                        </div>
                    </div>` : ''}
            </li>`;
    }

    _draw() {
        const { loading, targets, drafts, busy, message, error, adding } = this._state;
        if (loading) {
            render(nothing, this);
            return;
        }
        render(html`
            <section class="cayu-form-targets" aria-labelledby="cayu-ft-title">
                <h3 class="pf-label" id="cayu-ft-title">${get('forms.targets.title')}</h3>
                <p class="pf-hint pf-hint--small" id="cayu-ft-name-hint">${get('forms.targets.hint')}</p>
                <cayu-notice .message="${message}"></cayu-notice>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                ${targets.length ? html`<ul class="cayu-form-targets__list" role="list">${targets.map(target => this._target(target))}</ul>` : ''}
                ${adding ? html`
                    <form class="cayu-form-delivery__webhook cayu-form-targets__item" aria-label="${get('forms.targets.new')}"
                        @submit="${(e) => this._create(e)}">
                        ${this._fields('new', drafts.new)}
                        <div class="cayu-form-delivery__actions">
                            <button type="submit" class="pf-btn pf-btn--filled pf-btn--small" ?disabled="${busy === 'new'}">${get('forms.targets.create')}</button>
                            <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                @click="${() => this._set({ adding: false })}">${get('common.cancel')}</button>
                        </div>
                    </form>` : html`
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" @click="${() => this._add()}">+ ${get('forms.targets.add')}</button>`}
            </section>`, this);
    }
}

customElements.define('cayu-form-targets', FormTargets);
