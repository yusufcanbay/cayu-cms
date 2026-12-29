import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { holdDialog } from '../../../shared/components/Dialog.js';
import { foldArrow } from '../../../shared/components/Fold.js';
import { linkSummary, linkTargetDialog } from '../../../shared/components/LinkTargetDialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { baseLanguage, isEasy, languageName } from '../../../shared/utils/views.js';
import { MEDIA_KIND, PINBOARD_NOTE_STATUS } from '../../../shared/contracts.js';
import { todayOf } from '../../events/entity/EventModel.js';
import { pickMedia } from '../../media/boundary/MediaPicker.js';
import { siteLinks } from '../../pages/control/SiteLinks.js';
import { saveNote } from '../control/PinboardRequests.js';
import { textsRequired } from '../entity/PinboardModel.js';
import { draftChanged, draftTextChanged, noteDialogClosed } from '../entity/PinboardSlice.js';

/** Longest title and text — as the server keeps them (PinboardText). */
const MAX_TITLE = 120;
const MAX_TEXT = 300;
/** Lines of the text field: 300 characters without scrolling. */
const TEXT_ROWS = 4;
/** Width of the version of the picture shown beside its buttons (the smallest one the server makes). */
const PREVIEW_WIDTH = 480;
/** A required field in a closed fold: the fold opens, so the browser can show what is missing (invalid does not bubble — caught on the way down). */
const OPEN_FOLD = { handleEvent: (event) => event.target.closest('details')?.setAttribute('open', ''), capture: true };

/**
 * A new or changed note of the pinboard (ticket #55): title and text per language view, its last day, a picture, a link, online or not. The draft is in
 * the store (pinboard.dialog.draft); the server checks it and the reason shows above the fields.
 */
class PinboardNoteDialog extends BaseElement {
    extractState(state) {
        return { ...state.pinboard.dialog, error: state.pinboard.error };
    }

    connectedCallback() {
        this._release = holdDialog(this, () => {
            if (!this.state.saving) {
                store.dispatch(noteDialogClosed());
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
        store.dispatch(saveNote());
    }

    async _chooseImage() {
        const imageId = await pickMedia({ language: siteLinks().language, kind: MEDIA_KIND.IMAGE });
        if (imageId) {
            store.dispatch(draftChanged({ imageId }));
        }
    }

    async _chooseLink() {
        const link = await linkTargetDialog({ current: this.state.draft.link, removable: true, ...siteLinks() });
        // null: cancelled, '': removed
        if (link !== null) {
            store.dispatch(draftChanged({ link: link || null }));
        }
    }

    _viewName(view) {
        const name = languageName(baseLanguage(view));
        if (isEasy(view)) {
            return `${name} — ${get('events.easy')}`;
        }
        return name;
    }

    _fields(draft, view) {
        const typed = (field) => (event) => store.dispatch(draftTextChanged({ view, field, value: event.detail.value }));
        const required = textsRequired(draft, view);
        return html`
            <cayu-input small control-id="cayu-note-title-${view}" maxlength="${MAX_TITLE}" ?required="${required}" .label="${get('pinboard.title')}"
                .value="${draft.texts[view].title}" @field-change="${typed('title')}"></cayu-input>
            <cayu-textarea small control-id="cayu-note-text-${view}" maxlength="${MAX_TEXT}" rows="${TEXT_ROWS}" ?required="${required}"
                .label="${get('pinboard.text')}" .hint="${get('pinboard.textHint', { max: MAX_TEXT })}"
                .value="${draft.texts[view].text}" @field-change="${typed('text')}"></cayu-textarea>`;
    }

    /** One view: just the fields. Several: one fold per view, the first open, the others closed with what they hold in their line. */
    _texts(draft) {
        const views = Object.keys(draft.texts);
        if (views.length === 1) {
            return this._fields(draft, views[0]);
        }
        return views.map((view, index) => html`
            <details class="cayu-event-dialog__view" ?open="${index === 0}">
                <summary class="cayu-event-dialog__summary">
                    ${foldArrow()}
                    <span>${this._viewName(view)}</span>
                    <span class="pf-hint pf-hint--small">${draft.texts[view].title || get('events.textsEmpty')}</span>
                </summary>
                <div class="cayu-event-dialog__fields">${this._fields(draft, view)}</div>
            </details>`);
    }

    _image(draft) {
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="cayu-note-image-label">${get('pinboard.image')}</span>
                ${draft.imageId ? html`<img class="cayu-panel__thumb" src="/api/admin/media/${draft.imageId}/file?w=${PREVIEW_WIDTH}" alt="">` : ''}
                <div class="cayu-panel__actions">
                    <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="cayu-note-image-label" @click="${() => this._chooseImage()}">
                        ${get(draft.imageId ? 'pinboard.imageChange' : 'pinboard.imageChoose')}</button>
                    ${draft.imageId ? html`<button type="button" class="pf-btn pf-btn--text" aria-describedby="cayu-note-image-label"
                        @click="${() => store.dispatch(draftChanged({ imageId: null }))}">${get('pinboard.imageRemove')}</button>` : ''}
                </div>
            </div>`;
    }

    _link(draft) {
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="cayu-note-link-label">${get('pinboard.link')}</span>
                <span id="cayu-note-link-target">${linkSummary(draft.link, siteLinks())}</span>
                <div class="cayu-panel__actions">
                    <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="cayu-note-link-label cayu-note-link-target"
                        @click="${() => this._chooseLink()}">${get(draft.link ? 'linkTarget.change' : 'linkTarget.choose')}</button>
                </div>
            </div>`;
    }

    view() {
        const { draft, saving, error } = this.state;
        const online = (event) => store.dispatch(draftChanged({ status: event.detail.value ? PINBOARD_NOTE_STATUS.PUBLISHED : PINBOARD_NOTE_STATUS.DRAFT }));
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-note-dialog-title" @submit="${(event) => this._submit(event)}"
                    @invalid="${OPEN_FOLD}">
                    <h2 class="pf-dialog__title" id="cayu-note-dialog-title">${get(draft.id ? 'pinboard.edit' : 'pinboard.new')}</h2>
                    ${errorBanner(infoText(error))}
                    <div class="pf-dialog__body cayu-event-dialog">
                        ${this._texts(draft)}
                        <cayu-input small control-id="cayu-note-until" type="date" required min="${todayOf(new Date())}" .label="${get('pinboard.until')}"
                            .hint="${get('pinboard.untilHint')}" .value="${draft.visibleUntil}"
                            @field-change="${(event) => store.dispatch(draftChanged({ visibleUntil: event.detail.value }))}"></cayu-input>
                        ${this._image(draft)}
                        ${this._link(draft)}
                        <cayu-checkbox control-id="cayu-note-online" .label="${get('pinboard.online')}" .hint="${get('pinboard.onlineHint')}"
                            .checked="${draft.status === PINBOARD_NOTE_STATUS.PUBLISHED}" @field-change="${online}"></cayu-checkbox>
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}" @click="${() => store.dispatch(noteDialogClosed())}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                    </div>
                </form>
            </div>`;
    }
}

customElements.define('cayu-pinboard-note-dialog', PinboardNoteDialog);
