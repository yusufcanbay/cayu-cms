import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import store from '../../../store/Store.js';
import '../../../shared/components/WebhookAuthField.js';
import { addTarget, applyTarget, openTargets, removeTarget, renewTargetSecret, tryTarget } from '../control/DeliveryRequests.js';
import { DELIVERY_KINDS, targetChanged } from '../entity/Delivery.js';
import { NEW_TARGET, selectTargets, targetAddCancelled, targetAddStarted, targetDraftChanged, targetSecretCopied } from '../entity/FormTargetsSlice.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';

/**
 * <cayu-form-targets .formId="…">: more targets of a form besides its own (e.g. "Praxis Nord", "Praxisflow") — one
 * form, several purposes. Each has a mail address and, if wanted, an endpoint (with its own key); a page chooses the
 * target below its form. Saved on their own, apart from the form; the targets and their drafts are in the store (formTargets).
 */
class FormTargets extends BaseElement {
    extractState(state) {
        return { ...state.formTargets, targets: selectTargets(state.formTargets) };
    }

    set formId(id) {
        this._formId = id;
        if (this.isConnected) {
            store.dispatch(openTargets(id));
        }
    }

    connectedCallback() {
        super.connectedCallback();
        if (this._formId) {
            store.dispatch(openTargets(this._formId));
        }
    }

    _save(event, target) {
        event.preventDefault();
        store.dispatch(applyTarget({ id: target.id }));
    }

    _create(event) {
        event.preventDefault();
        store.dispatch(addTarget());
    }

    async _delete(target) {
        const confirmed = await confirmDialog({ title: get('forms.targets.deleteTitle', { name: target.name }),
            text: get('forms.targets.deleteText'), confirmLabel: get('forms.targets.delete'), danger: true });
        if (confirmed) {
            store.dispatch(removeTarget({ id: target.id, name: target.name }));
        }
    }

    async _copy(target) {
        await navigator.clipboard?.writeText(target.secret);
        store.dispatch(targetSecretCopied());
    }

    _add() {
        store.dispatch(targetAddStarted());
        // the store draws on the next microtask: the field must be there now to get the focus
        this.triggerViewUpdate();
        this.querySelector('#cayu-ft-new-name')?.focus();
    }

    /** The fields of a target — the same for a new one and a saved one. */
    _fields(key, draft) {
        const changeTo = (field, value) => store.dispatch(targetDraftChanged({ key, field, value }));
        const change = (field) => (event) => changeTo(field, event.target.value);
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
                ${DELIVERY_KINDS.map(option => html`
                    <label class="pf-chip cayu-form-delivery__kind ${draft.kind === option ? 'pf-chip--selected' : ''}">
                        <input class="pf-visually-hidden" type="radio" name="cayu-ft-${key}-kind" .value="${option}"
                            .checked="${draft.kind === option}" @change="${() => changeTo('kind', option)}">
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
                    @auth-change="${(event) => changeTo('auth', event.detail)}"></cayu-webhook-auth>` : ''}`;
    }

    _target(target) {
        const draft = this.state.drafts[target.id];
        const busy = this.state.busy === target.id;
        const changed = targetChanged(draft, target);
        return html`
            <li class="cayu-form-targets__item">
                <form class="cayu-form-delivery__webhook" aria-label="${target.name}" @submit="${(event) => this._save(event, target)}">
                    ${this._fields(target.id, draft)}
                    <div class="cayu-form-delivery__actions">
                        <button type="submit" class="pf-btn pf-btn--filled pf-btn--small" ?disabled="${busy || !changed}">${get('forms.delivery.apply')}</button>
                        ${target.webhookUrl && !changed ? html`<button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${busy}"
                            @click="${() => store.dispatch(tryTarget({ id: target.id }))}">${get('forms.delivery.test')}</button>` : ''}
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
                                @click="${() => store.dispatch(renewTargetSecret({ id: target.id }))}">${get('forms.delivery.renew')}</button>
                        </div>
                    </div>` : ''}
            </li>`;
    }

    view() {
        const { loading, targets, drafts, busy, message, error } = this.state;
        const adding = Boolean(drafts[NEW_TARGET]);
        if (loading) {
            return nothing;
        }
        return html`
            <section class="cayu-form-targets" aria-labelledby="cayu-ft-title">
                <h3 class="pf-label" id="cayu-ft-title">${get('forms.targets.title')}</h3>
                <p class="pf-hint pf-hint--small" id="cayu-ft-name-hint">${get('forms.targets.hint')}</p>
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${targets.length ? html`<ul class="cayu-form-targets__list" role="list">${targets.map(target => this._target(target))}</ul>` : ''}
                ${adding ? html`
                    <form class="cayu-form-delivery__webhook cayu-form-targets__item" aria-label="${get('forms.targets.new')}"
                        @submit="${(event) => this._create(event)}">
                        ${this._fields(NEW_TARGET, drafts[NEW_TARGET])}
                        <div class="cayu-form-delivery__actions">
                            <button type="submit" class="pf-btn pf-btn--filled pf-btn--small" ?disabled="${busy === NEW_TARGET}">${get('forms.targets.create')}</button>
                            <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                @click="${() => store.dispatch(targetAddCancelled())}">${get('common.cancel')}</button>
                        </div>
                    </form>` : html`
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" @click="${() => this._add()}">+ ${get('forms.targets.add')}</button>`}
            </section>`;
    }
}

customElements.define('cayu-form-targets', FormTargets);
