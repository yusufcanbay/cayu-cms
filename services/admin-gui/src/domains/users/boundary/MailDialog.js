import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { holdEscape } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import '../../../shared/components/Field/CayuInput.js';
import { saveMail } from '../control/UsersRequests.js';
import { mailAddressTyped, mailDialogClosed } from '../entity/UsersSlice.js';

/** Longest mail address (RFC 5321, section 4.5.3.1.3: a path of at most 256 characters, minus the angle brackets). */
const MAIL_MAX = 254;

/** The mail address of a person (ticket #8): empty removes it. The draft is in the store (users.mail). */
class MailDialog extends BaseElement {
    extractState(state) {
        return { ...state.users.mail, error: state.users.error };
    }

    connectedCallback() {
        this._release = holdEscape(this, () => {
            if (!this.state.saving) {
                store.dispatch(mailDialogClosed());
            }
        });
        super.connectedCallback();
        this.querySelector('input')?.focus();
    }

    disconnectedCallback() {
        this._release();
        super.disconnectedCallback();
    }

    _submit(event) {
        event.preventDefault();
        store.dispatch(saveMail());
    }

    view() {
        const { user, address, saving, error } = this.state;
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-mail-title" @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-mail-title">${get('users.mailOf', { name: user.name })}</h2>
                    <p class="pf-dialog__text">${get('users.mailHint')}</p>
                    ${errorBanner(infoText(error))}
                    <div class="pf-dialog__body">
                        <cayu-input control-id="cayu-user-mail" type="email" autocomplete="off" maxlength="${MAIL_MAX}" .label="${get('users.mail')}"
                            .value="${address}" @field-change="${(event) => store.dispatch(mailAddressTyped(event.detail.value))}"></cayu-input>
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}" @click="${() => store.dispatch(mailDialogClosed())}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                    </div>
                </form>
            </div>`;
    }
}

customElements.define('cayu-mail-dialog', MailDialog);
