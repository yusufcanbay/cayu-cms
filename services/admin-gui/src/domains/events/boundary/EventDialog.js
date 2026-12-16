import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { holdEscape } from '../../../shared/components/Dialog.js';
import { foldArrow } from '../../../shared/components/Fold.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { baseLanguage, isEasy, languageName } from '../../../shared/utils/views.js';
import { EVENT_STATUS, REPEAT_EVERY } from '../../../shared/contracts.js';
import { saveEvent } from '../control/EventsRequests.js';
import { categoryName } from '../entity/EventModel.js';
import { choosableCategories, draftCategoryToggled, draftChanged, draftTextChanged, eventDialogClosed } from '../entity/EventsSlice.js';

/** Longest title, place and note — as the server keeps them (EventDto). */
const MAX_TITLE = 200;
const MAX_PLACE = 200;
const MAX_NOTE = 500;
/** A required field in a closed fold: the fold opens, so the browser can show what is missing (invalid does not bubble — caught on the way down). */
const OPEN_FOLD = { handleEvent: (event) => event.target.closest('details')?.setAttribute('open', ''), capture: true };
/** Lines of the note field. */
const NOTE_ROWS = 2;
/** Most places and persons per registration — as the server allows them (RegistrationDto). */
const MAX_PLACES = 5000;
const MAX_PERSONS = 50;
/** At least one place and one person — none would be no registration. */
const AT_LEAST_ONE = 1;

/**
 * A new or changed date (ticket #32): when (one or several days, times, repeated), the texts per language view, the categories, online or not.
 * The draft is in the store (events.dialog.draft); the server checks what makes no sense and the reason shows above the fields.
 */
class EventDialog extends BaseElement {
    extractState(state) {
        return { ...state.events.dialog, categories: choosableCategories(state.events.categories, state.events.scope), error: state.events.error,
            noPrivacyPage: state.registrationSettings.draft?.privacyPage === '' };
    }

    connectedCallback() {
        this._release = holdEscape(this, () => {
            if (!this.state.saving) {
                store.dispatch(eventDialogClosed());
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
        store.dispatch(saveEvent());
    }

    _changed(field) {
        return (event) => store.dispatch(draftChanged({ [field]: event.detail.value }));
    }

    _viewName(view) {
        const name = languageName(baseLanguage(view));
        if (isEasy(view)) {
            return `${name} — ${get('events.easy')}`;
        }
        return name;
    }

    _texts(draft) {
        const typed = (view, field) => (event) => store.dispatch(draftTextChanged({ view, field, value: event.detail.value }));
        // one fold per language view: the first open, the others closed with what they hold in their line — the dialog stays short with many languages
        return Object.keys(draft.texts).map((view, index) => html`
            <details class="cayu-event-dialog__view" ?open="${index === 0}">
                <summary class="cayu-event-dialog__summary">
                    ${foldArrow()}
                    <span>${this._viewName(view)}</span>
                    <span class="pf-hint pf-hint--small">${draft.texts[view].title || get('events.textsEmpty')}</span>
                </summary>
                <div class="cayu-event-dialog__fields">
                    <cayu-input small control-id="cayu-event-title-${view}" maxlength="${MAX_TITLE}" ?required="${index === 0}" .label="${get('events.title')}"
                        .value="${draft.texts[view].title}" @field-change="${typed(view, 'title')}"></cayu-input>
                    <cayu-input small control-id="cayu-event-place-${view}" maxlength="${MAX_PLACE}" .label="${get('events.place')}"
                        .value="${draft.texts[view].place}" @field-change="${typed(view, 'place')}"></cayu-input>
                    <cayu-textarea small control-id="cayu-event-note-${view}" maxlength="${MAX_NOTE}" rows="${NOTE_ROWS}" .label="${get('events.note')}"
                        .value="${draft.texts[view].note}" @field-change="${typed(view, 'note')}"></cayu-textarea>
                </div>
            </details>`);
    }

    _when(draft) {
        const repeats = [{ value: '', label: get('events.repeatNone') },
            ...Object.values(REPEAT_EVERY).map(every => ({ value: every, label: get(`events.repeatEvery.${every}`) }))];
        return html`
            <div class="cayu-event-dialog__row">
                <cayu-input small control-id="cayu-event-start" type="date" required .label="${get('events.startDate')}" .value="${draft.startDate}"
                    @field-change="${this._changed('startDate')}"></cayu-input>
                ${draft.repeat ? '' : html`<div>
                    <cayu-input small control-id="cayu-event-end" type="date" describedby="cayu-event-end-hint" .label="${get('events.endDate')}"
                        .value="${draft.endDate}" min="${draft.startDate}" @field-change="${this._changed('endDate')}"></cayu-input>
                    <p class="pf-hint pf-hint--small cayu-event-dialog__below" id="cayu-event-end-hint">${get('events.endDateHint')}</p>
                </div>`}
            </div>
            <div class="cayu-event-dialog__row">
                <cayu-input small control-id="cayu-event-from" type="time" .label="${get('events.startTime')}" .value="${draft.startTime}"
                    @field-change="${this._changed('startTime')}"></cayu-input>
                <cayu-input small control-id="cayu-event-to" type="time" .label="${get('events.endTime')}" .value="${draft.endTime}"
                    @field-change="${this._changed('endTime')}"></cayu-input>
            </div>
            <div class="cayu-event-dialog__row">
                <cayu-select small control-id="cayu-event-repeat" .label="${get('events.repeat')}" .value="${draft.repeat}" .options="${repeats}"
                    @field-change="${this._changed('repeat')}"></cayu-select>
                ${draft.repeat ? html`
                    <cayu-input small control-id="cayu-event-until" type="date" required .label="${get('events.until')}" .value="${draft.until}"
                        min="${draft.startDate}" @field-change="${this._changed('until')}"></cayu-input>` : ''}
            </div>`;
    }

    /** Sign-up for the date (ticket #31): off, or places per day, persons per registration, choice of days (repeated only) and the last day. */
    _registration(draft) {
        return html`
            <details class="cayu-event-dialog__view" ?open="${draft.registration}">
                <summary class="cayu-event-dialog__summary">
                    ${foldArrow()}
                    <span>${get('events.registration.title')}</span>
                    <span class="pf-hint pf-hint--small">${draft.registration ? get('events.registration.on', { places: draft.places })
                        : get('events.registration.off')}</span>
                </summary>
                <div class="cayu-event-dialog__fields">
                    <cayu-checkbox control-id="cayu-event-registration" .label="${get('events.registration.enabled')}"
                        .hint="${get('events.registration.enabledHint')}" .checked="${draft.registration}"
                        @field-change="${this._changed('registration')}"></cayu-checkbox>
                    ${draft.registration && this.state.noPrivacyPage ? html`
                        <p class="pf-banner pf-banner--warning" role="status">${get('events.registration.noPrivacy')}</p>` : ''}
                    ${draft.registration ? html`
                        <div class="cayu-event-dialog__row">
                            <cayu-input small control-id="cayu-event-places" type="number" required .min="${AT_LEAST_ONE}" .max="${MAX_PLACES}"
                                .label="${draft.repeat ? get('events.registration.placesPerDay') : get('events.registration.places')}" .value="${draft.places}"
                                @field-change="${this._changed('places')}"></cayu-input>
                            <cayu-input small control-id="cayu-event-persons" type="number" required .min="${AT_LEAST_ONE}" .max="${MAX_PERSONS}"
                                .label="${get('events.registration.personsMax')}" .value="${draft.personsMax}"
                                @field-change="${this._changed('personsMax')}"></cayu-input>
                        </div>
                        <div>
                            <cayu-input small control-id="cayu-event-last-day" type="date" describedby="cayu-event-last-day-hint"
                                .label="${get('events.registration.lastDay')}" .value="${draft.lastDay}" @field-change="${this._changed('lastDay')}"></cayu-input>
                            <p class="pf-hint pf-hint--small cayu-event-dialog__below" id="cayu-event-last-day-hint">${get('events.registration.lastDayHint')}</p>
                        </div>
                        ${draft.repeat ? html`
                            <cayu-checkbox control-id="cayu-event-days" .label="${get('events.registration.daysSelectable')}"
                                .hint="${get('events.registration.daysSelectableHint')}" .checked="${draft.daysSelectable}"
                                @field-change="${this._changed('daysSelectable')}"></cayu-checkbox>` : ''}
                        <cayu-checkbox control-id="cayu-event-waitlist" .label="${get('events.registration.waitlist')}"
                            .hint="${get('events.registration.waitlistHint')}" .checked="${draft.waitlist}"
                            @field-change="${this._changed('waitlist')}"></cayu-checkbox>` : ''}
                </div>
            </details>`;
    }

    /** The categories as a fold like the other parts: closed, its line names the ticked ones. */
    _categories(draft, categories) {
        if (!categories.length) {
            return '';
        }
        const view = Object.keys(draft.texts)[0];
        const ticked = categories.filter(category => draft.categories.includes(category.id)).map(category => categoryName(category, view));
        return html`
            <details class="cayu-event-dialog__view">
                <summary class="cayu-event-dialog__summary">
                    ${foldArrow()}
                    <span>${get('events.categories')}</span>
                    <span class="pf-hint pf-hint--small">${ticked.length ? ticked.join(', ') : get('events.categoriesNone')}</span>
                </summary>
                <fieldset class="cayu-event-dialog__fields cayu-event-dialog__categories">
                    <legend class="pf-visually-hidden">${get('events.categories')}</legend>
                    ${categories.map(category => html`
                        <label class="pf-checkbox">
                            <input type="checkbox" .checked="${draft.categories.includes(category.id)}"
                                @change="${() => store.dispatch(draftCategoryToggled(category.id))}">
                            ${categoryName(category, view)}
                        </label>`)}
                </fieldset>
            </details>`;
    }

    view() {
        const { draft, saving, categories, error } = this.state;
        let title = get('events.new');
        if (draft.id) {
            title = get('events.edit');
        }
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-event-dialog-title" @submit="${(event) => this._submit(event)}"
                    @invalid="${OPEN_FOLD}">
                    <h2 class="pf-dialog__title" id="cayu-event-dialog-title">${title}</h2>
                    ${errorBanner(infoText(error))}
                    <div class="pf-dialog__body cayu-event-dialog">
                        ${this._when(draft)}
                        ${this._registration(draft)}
                        ${this._texts(draft)}
                        ${this._categories(draft, categories)}
                        <cayu-checkbox control-id="cayu-event-online" .label="${get('events.online')}" .hint="${get('events.onlineHint')}"
                            .checked="${draft.status === EVENT_STATUS.PUBLISHED}"
                            @field-change="${(event) => store.dispatch(draftChanged({ status: event.detail.value ? EVENT_STATUS.PUBLISHED : EVENT_STATUS.DRAFT }))}"></cayu-checkbox>
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}" @click="${() => store.dispatch(eventDialogClosed())}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                    </div>
                </form>
            </div>`;
    }
}

customElements.define('cayu-event-dialog', EventDialog);
