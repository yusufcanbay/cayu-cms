import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import '../../../shared/components/Field/CayuSelect.js';
import { pageTitle } from '../../../shared/utils/views.js';
import { homePageChoices } from '../entity/SettingsDraft.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { openFrameSettings, saveFrameSettings } from '../control/FrameRequests.js';
import { LEGAL_KINDS, frameSwitchToggled, legalPageChosen } from '../entity/FrameSettingsSlice.js';

/** The card of the frame for other programs under the same domain (e.g. a shop) in the settings, admins only: one switch, off by default; switched on, the pages of the legal texts. */
class FrameSettings extends BaseElement {
    extractState(state) {
        return { ...state.frameSettings, pages: homePageChoices(state.pages.list), language: state.settings.draft?.defaultLanguage };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openFrameSettings());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveFrameSettings());
    }

    /** No page, or one of the pages by its title in the default language. */
    _pageOptions(pages, language) {
        const none = { value: '', label: get('settings.frame.noPage') };
        return [none, ...pages.map(page => ({ value: page.id, label: pageTitle(page, language) }))];
    }

    _legalPages(draft, pages, language) {
        return html`
            <fieldset class="cayu-settings__group">
                <legend class="pf-field__label">${get('settings.frame.legal')}</legend>
                <p class="pf-hint">${get('settings.frame.legalHint')}</p>
                ${LEGAL_KINDS.map(kind => html`
                    <cayu-select control-id="cayu-frame-${kind}" .label="${get(`settings.frame.${kind}`)}" .value="${draft[kind]}"
                        .options="${this._pageOptions(pages, language)}"
                        @field-change="${(event) => store.dispatch(legalPageChosen({ kind, page: event.detail.value }))}"></cayu-select>`)}
            </fieldset>`;
    }

    view() {
        const { loading, draft, saving, message, error, pages, language } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-frame">
                <h2 class="pf-section__title" id="cayu-settings-frame">${get('settings.frame.title')}</h2>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading || !draft ? '' : html`
                    <form @submit="${(event) => this._save(event)}">
                        <cayu-checkbox .label="${get('settings.frame.switch')}" .hint="${get('settings.frame.hint')}" .checked="${draft.enabled}"
                            @field-change="${(event) => store.dispatch(frameSwitchToggled(event.detail.value))}"></cayu-checkbox>
                        ${draft.enabled ? this._legalPages(draft, pages, language) : ''}
                        <div class="pf-section__actions">
                            <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${saving}">${get('settings.frame.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }
}

customElements.define('cayu-frame-settings', FrameSettings);
