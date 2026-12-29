import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import store from '../../../store/Store.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { siteViews } from '../../../shared/utils/views.js';
import { PINBOARD_NOTE_STATUS } from '../../../shared/contracts.js';
import { todayOf } from '../../events/entity/EventModel.js';
import './PinboardNoteDialog.js';
import { removeNoteAsked } from './NoteRemoval.js';
import { loadNotes } from '../control/PinboardRequests.js';
import { dayLabel, splitByToday, titleOf } from '../entity/PinboardModel.js';
import { noteDialogOpened, pinboardPageOpened } from '../entity/PinboardSlice.js';

/**
 * The notes of the pinboard (ticket #55): those that hang, then those over, which can be put up again; new and changed in a dialog. The state lives in
 * the store (entity/PinboardSlice.js), the requests in control/PinboardRequests.js.
 */
class PinboardPage extends BaseElement {
    extractState(state) {
        return { ...state.pinboard, site: state.site.site };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(pinboardPageOpened());
        store.dispatch(loadNotes());
    }

    /** The first view of the website: titles are shown in it. */
    _view() {
        return siteViews(this.state.site)[0];
    }

    _open(note) {
        store.dispatch(noteDialogOpened({ note, views: siteViews(this.state.site), now: new Date() }));
    }

    _row(note, over) {
        const title = titleOf(note, this._view());
        const locale = document.documentElement.lang || 'de';
        const online = note.status === PINBOARD_NOTE_STATUS.PUBLISHED && !over;
        return html`
            <tr>
                <td>${title}</td>
                <td>${dayLabel(note.visibleUntil, locale)}</td>
                <td><span class="pf-badge${online ? ' pf-badge--success' : ''}">${get(over ? 'pinboard.isOver' : `pinboard.status.${note.status}`)}</span></td>
                <td>
                    <div class="cayu-row-actions">
                        ${over ? html`
                            <button type="button" class="pf-btn pf-btn--text" @click="${() => this._open(note)}"
                                aria-label="${get('pinboard.againOf', { title })}">${get('pinboard.again')}</button>` : html`
                            <button type="button" class="pf-icon-btn" @click="${() => this._open(note)}" aria-label="${get('pinboard.editOf', { title })}">${icon('pencil')}</button>`}
                        <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => removeNoteAsked(note)}"
                            aria-label="${get('pinboard.removeOf', { title })}">${icon('trash')}</button>
                    </div>
                </td>
            </tr>`;
    }

    _table(id, caption, notes, over) {
        return html`
            <section class="pf-card pf-table-card" aria-labelledby="${id}">
                <div class="pf-table-wrap">
                    <table class="pf-table">
                        <caption class="pf-section__title cayu-events-caption" id="${id}">${caption}</caption>
                        <thead>
                            <tr>
                                <th scope="col">${get('pinboard.title')}</th>
                                <th scope="col">${get('pinboard.until')}</th>
                                <th scope="col">${get('pinboard.state')}</th>
                                <th scope="col" class="cayu-table-actions-col"><span class="pf-visually-hidden">${get('pages.col.actions')}</span></th>
                            </tr>
                        </thead>
                        <tbody>${notes.map(note => this._row(note, over))}</tbody>
                    </table>
                </div>
            </section>`;
    }

    _lists() {
        const { current, over } = splitByToday(this.state.list, todayOf(new Date()));
        return html`
            ${current.length ? this._table('cayu-pinboard-current', get('pinboard.current'), current, false) : html`<p class="pf-hint">${get('pinboard.none')}</p>`}
            ${over.length ? this._table('cayu-pinboard-over', get('pinboard.over'), over, true) : ''}`;
    }

    view() {
        const { loading, message, error, dialog } = this.state;
        const actions = loading ? '' : html`
            <button type="button" class="pf-btn pf-btn--filled" @click="${() => this._open(null)}">${icon('plus')} ${get('pinboard.new')}</button>`;
        return html`
            <div class="pf-page">
                ${pageHeader(get('pinboard.pageTitle'), get('pinboard.subtitle'), actions)}
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${dialog ? '' : errorBanner(infoText(error))}
                ${loading ? spinner() : this._lists()}
            </div>
            ${dialog ? html`<cayu-pinboard-note-dialog></cayu-pinboard-note-dialog>` : ''}`;
    }
}

customElements.define('cayu-pinboard-page', PinboardPage);
