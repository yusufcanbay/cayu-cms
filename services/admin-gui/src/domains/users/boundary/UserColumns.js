import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { changeReviewer } from '../control/UsersRequests.js';
import { choosesReviewer, mailDialogOpened } from '../entity/UsersSlice.js';

/*
 * Columns of the list of people for the four-eyes principle (ticket #8): the mail address (mails about reviews go there)
 * and whether a person of the editorial team may review.
 */

/** The address as a button to change it, or "Hinzufügen". */
export function mailCell(user) {
    if (user.mail) {
        return html`<button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => store.dispatch(mailDialogOpened(user))}"
            aria-label="${user.mail}, ${get('users.mailOf', { name: user.name })}">${user.mail}</button>`;
    }
    return html`<button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => store.dispatch(mailDialogOpened(user))}"
        aria-label="${get('users.addMailFor', { name: user.name })}">${get('users.addMail')}</button>`;
}

/** The box shows what is saved: refused or cancelled at the passkey, it goes back. */
async function changeReviewerIn(box, user) {
    const changed = await store.dispatch(changeReviewer({ user, reviewer: box.checked }));
    if (changed.error) {
        box.checked = Boolean(user.reviewer);
    }
}

/** "darf freigeben" for the editorial team; admins review always. */
export function reviewerCell(user) {
    if (!choosesReviewer(user)) {
        return get('users.reviewerAlways');
    }
    return html`
        <label class="pf-checkbox">
            <input class="pf-checkbox__input" type="checkbox" .checked="${Boolean(user.reviewer)}"
                aria-label="${get('users.reviewerOf', { name: user.name })}"
                @change="${(event) => changeReviewerIn(event.target, user)}">
            <span class="pf-checkbox__box" aria-hidden="true"></span>
            <span class="pf-checkbox__label" aria-hidden="true">${get('users.reviewer')}</span>
        </label>`;
}
