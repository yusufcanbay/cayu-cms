import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { holdDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { saveDateCategories } from '../control/UsersRequests.js';
import { dateCategoriesClosed, dateCategoryName, dateCategoryToggled, existingCategories } from '../entity/UsersSlice.js';

/** The categories of dates a person of the editorial team looks after (ticket #32). None ticked = all dates. The choice is in the store (users.dateCategories). */
class DateCategoriesDialog extends BaseElement {
    extractState(state) {
        return { ...state.users.dateCategories, categories: state.users.categories, error: state.users.error };
    }

    connectedCallback() {
        this._release = holdDialog(this, () => {
            if (!this.state.saving) {
                store.dispatch(dateCategoriesClosed());
            }
        });
        super.connectedCallback();
        // without any category there is nothing to tick: the first button
        this.querySelector('input, button').focus();
    }

    disconnectedCallback() {
        this._release();
        super.disconnectedCallback();
    }

    _submit(event) {
        event.preventDefault();
        store.dispatch(saveDateCategories());
    }

    view() {
        const { user, chosen, categories, saving, error } = this.state;
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-date-categories-title" @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-date-categories-title">${get('users.dateCategoriesOf', { name: user.name })}</h2>
                    <p class="pf-dialog__text">${get('users.dateCategoriesHint')}</p>
                    ${existingCategories(categories, user.eventCategories).length < user.eventCategories.length
                        ? html`<p class="pf-dialog__text">${get('users.dateCategoriesGoneHint')}</p>` : ''}
                    ${errorBanner(infoText(error))}
                    <fieldset class="pf-dialog__body cayu-areas">
                        <legend class="pf-visually-hidden">${get('users.dateCategories')}</legend>
                        ${categories?.length ? categories.map(category => html`
                            <label class="pf-checkbox">
                                <input type="checkbox" .checked="${chosen.includes(category.id)}" @change="${() => store.dispatch(dateCategoryToggled(category.id))}">
                                ${dateCategoryName(category)}
                            </label>`) : html`<p>${get('users.noDateCategories')}</p>`}
                    </fieldset>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}" @click="${() => store.dispatch(dateCategoriesClosed())}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                    </div>
                </form>
            </div>`;
    }
}

customElements.define('cayu-date-categories-dialog', DateCategoriesDialog);
