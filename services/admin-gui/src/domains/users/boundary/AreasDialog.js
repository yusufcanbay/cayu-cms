import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { holdDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { levelOf } from '../../menu/entity/MenuModel.js';
import { saveAreas } from '../control/UsersRequests.js';
import { areaChoices, areaToggled, areasClosed, areasInMenu, entryLabel } from '../entity/UsersSlice.js';

/**
 * The areas of a person of the editorial team (ticket #34): entries of the main menu, each with its sub-entries. None ticked = the whole
 * website. The choice is in the store (users.areas).
 */
class AreasDialog extends BaseElement {
    extractState(state) {
        return { ...state.users.areas, error: state.users.error };
    }

    connectedCallback() {
        this._release = holdDialog(this, () => {
            if (!this.state.saving) {
                store.dispatch(areasClosed());
            }
        });
        super.connectedCallback();
        // a website without pages has nothing to tick: the first button
        this.querySelector('input, button').focus();
    }

    disconnectedCallback() {
        this._release();
        super.disconnectedCallback();
    }

    _submit(event) {
        event.preventDefault();
        store.dispatch(saveAreas());
    }

    view() {
        const { user, menu, pages, saving, error } = this.state;
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-areas-title" @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-areas-title">${get('users.areasOf', { name: user.name })}</h2>
                    <p class="pf-dialog__text">${get('users.areasHint')}</p>
                    ${areasInMenu(menu, user.areas).length < user.areas.length ? html`<p class="pf-dialog__text">${get('users.areasGoneHint')}</p>` : ''}
                    ${errorBanner(infoText(error))}
                    <fieldset class="pf-dialog__body cayu-areas">
                        <legend class="pf-visually-hidden">${get('users.areas')}</legend>
                        ${areaChoices(menu).map(entry => html`
                            <label class="pf-checkbox cayu-areas__entry cayu-areas__entry--level-${levelOf(entry)}">
                                <input type="checkbox" .checked="${pages.includes(entry.pageId)}"
                                    @change="${() => store.dispatch(areaToggled(entry.pageId))}">
                                ${entryLabel(entry)}
                            </label>`)}
                    </fieldset>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}" @click="${() => store.dispatch(areasClosed())}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                    </div>
                </form>
            </div>`;
    }
}

customElements.define('cayu-areas-dialog', AreasDialog);
