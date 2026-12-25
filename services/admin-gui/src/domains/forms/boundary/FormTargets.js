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
import { EMAIL_MAX } from '../../../shared/utils/textLimits.js';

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

    _add() {
        store.dispatch(targetAddStarted());
        // the store draws on the next microtask: the field must be there now to get the focus
        this.triggerViewUpdate();
        this.querySelector('#cayu-ft-new-name')?.focus();
    }

    /** The fields of a target — the same for a new one and a saved one. */
    _fields(key, draft) {
        const changeTo = (field, value) => store.dispatch(targetDraftChanged({ key, field, value }));
        const change = (field) => (event) => changeTo(field, event.detail.value);
        return html`
            <cayu-input control-id="cayu-ft-${key}-name" required maxlength="100" describedby="cayu-ft-name-hint" .label="${get('forms.targets.name')}"
                .value="${draft.name}" @field-change="${change('name')}"></cayu-input>
            <cayu-input control-id="cayu-ft-${key}-email" type="email" required maxlength="${EMAIL_MAX}" .label="${get('forms.recipient')}"
                .value="${draft.recipientEmail}" @field-change="${change('recipientEmail')}"></cayu-input>
            <cayu-chip-group .label="${get('forms.delivery.title')}" .value="${draft.kind}"
                .options="${DELIVERY_KINDS.map(option => ({ value: option, label: get(`forms.delivery.kinds.${option}`) }))}"
                @field-change="${change('kind')}"></cayu-chip-group>
            ${draft.kind === 'webhook' ? html`
                <cayu-input control-id="cayu-ft-${key}-url" type="url" required maxlength="1000" autocomplete="off" placeholder="https://"
                    .label="${get('forms.delivery.url')}" .value="${draft.webhookUrl}" @field-change="${change('webhookUrl')}"></cayu-input>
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
                    <cayu-secret-copy control-id="cayu-ft-${target.id}-secret" .label="${get('forms.delivery.secret')}" .value="${target.secret}"
                        .copyLabel="${get('forms.delivery.copy')}" .renewLabel="${get('forms.delivery.renew')}" .busy="${busy}"
                        @copied="${() => store.dispatch(targetSecretCopied())}"
                        @renew="${() => store.dispatch(renewTargetSecret({ id: target.id }))}"></cayu-secret-copy>` : ''}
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
