import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { ownChangeWaits } from '../entity/ReviewSlice.js';
import './RejectDialog.js';

/**
 * The four-eyes principle in the editor (ticket #8): whether the page waits for review, why it was sent back, that one's
 * own change is reviewed by another person — and the dialog of the reason (which then says itself what went wrong). The state is in the store (review slice).
 */
class PageReview extends BaseElement {
    extractState(state) {
        return state.review;
    }

    view() {
        const { page: review, rejecting, message, error } = this.state;
        return html`
            <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
            ${rejecting ? '' : errorBanner(infoText(error))}
            ${review?.waiting ? html`
                <p class="pf-banner pf-banner--info" role="status">
                    ${get('review.waiting', { by: review.waiting.by, date: formatDateTime(review.waiting.at) })}</p>` : ''}
            ${ownChangeWaits(review) ? html`<p class="pf-banner pf-banner--info">${get('review.ownChange')}</p>` : ''}
            ${review?.rejected ? html`
                <p class="pf-banner pf-banner--warning" role="status">
                    ${get('review.rejected', { by: review.rejected.by, reason: review.rejected.reason })}</p>` : ''}
            ${rejecting ? html`<cayu-reject-dialog></cayu-reject-dialog>` : ''}`;
    }
}

customElements.define('cayu-page-review', PageReview);
