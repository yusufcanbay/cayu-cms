import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { holdDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import '../../../shared/components/Field/CayuTextarea.js';
import { rejectPage } from '../control/ReviewRequests.js';
import { REASON_MAX, reasonTyped, reasonValid, rejectClosed } from '../entity/ReviewSlice.js';

/** Rows of the reason field: room for a few sentences. */
const REASON_ROWS = 4;

/** Sending a waiting page back (ticket #8): the reason is required, the person who handed it in reads it. Draft in the store. */
class RejectDialog extends BaseElement {
    extractState(state) {
        return { ...state.review.rejecting, error: state.review.error, pageId: state.editor.page?.id };
    }

    connectedCallback() {
        this._release = holdDialog(this, () => {
            if (!this.state.saving) {
                store.dispatch(rejectClosed());
            }
        });
        super.connectedCallback();
        this.querySelector('textarea')?.focus();
    }

    disconnectedCallback() {
        this._release();
        super.disconnectedCallback();
    }

    _submit(event) {
        event.preventDefault();
        if (reasonValid(this.state.reason)) {
            store.dispatch(rejectPage(this.state.pageId));
        }
    }

    view() {
        const { reason, saving, error } = this.state;
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-reject-title" @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-reject-title">${get('review.rejectTitle')}</h2>
                    <p class="pf-dialog__text">${get('review.rejectHint')}</p>
                    ${errorBanner(infoText(error))}
                    <div class="pf-dialog__body">
                        <cayu-textarea control-id="cayu-reject-reason" required rows="${REASON_ROWS}" maxlength="${REASON_MAX}" .label="${get('review.reason')}"
                            .value="${reason}" @field-change="${(event) => store.dispatch(reasonTyped(event.detail.value))}"></cayu-textarea>
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}" @click="${() => store.dispatch(rejectClosed())}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving || !reasonValid(reason)}">${get('review.reject')}</button>
                    </div>
                </form>
            </div>`;
    }
}

customElements.define('cayu-reject-dialog', RejectDialog);
