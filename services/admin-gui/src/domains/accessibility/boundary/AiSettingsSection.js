import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import store from '../../../store/Store.js';
import { openAiSettings, saveAiDraft } from '../control/AccessibilityRequests.js';
import { PROVIDERS } from '../entity/AiPresets.js';
import { aiChanged, keyTyped, providerChosen } from '../entity/AiSettingsSlice.js';

/** The longest address, model name and key the server keeps (core: AiSettingsDto). */
const URL_MAX = 1000;
const MODEL_MAX = 100;
const KEY_MAX = 500;

/**
 * The AI check (admins): off by default. Switched on, a page goes to the chosen service when someone asks for it —
 * the section says plainly what leaves the website and that a contract (AVV) is needed with a service on the internet.
 * The draft lives in the store (entity/AiSettingsSlice.js).
 */
class AiSettingsSection extends BaseElement {
    extractState(state) {
        return { ...state.aiSettings, form: state.aiSettings.draft };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openAiSettings());
    }

    _change(name, value) {
        store.dispatch(aiChanged({ [name]: value }));
    }

    /** removeKey: the stored key goes (the button beside it); else a key typed replaces it. */
    _save(event, removeKey = false) {
        event?.preventDefault();
        store.dispatch(saveAiDraft(removeKey));
    }

    view() {
        const { loading, form, apiKey, saving, saved, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-ai-title">
                <h2 class="pf-section__title" id="cayu-ai-title">${get('accessibility.ai.title')}</h2>
                <p class="pf-hint">${get('accessibility.ai.intro')}</p>
                <p class="pf-banner pf-banner--warning">${get('accessibility.ai.warning')}</p>
                ${errorBanner(infoText(error))}
                ${loading || !form ? '' : html`
                    <form class="cayu-ai-settings" @submit="${(event) => this._save(event)}" novalidate>
                        ${this._checkbox('enabled', 'accessibility.ai.enabled', null)}
                        <cayu-select control-id="cayu-ai-provider" .label="${get('accessibility.ai.provider')}"
                            .hint="${get(`accessibility.ai.providerHints.${form.provider}`)}" .value="${form.provider}"
                            .options="${PROVIDERS.map(provider => ({ value: provider, label: get(`accessibility.ai.providers.${provider}`) }))}"
                            @field-change="${(event) => store.dispatch(providerChosen(event.detail.value))}"></cayu-select>
                        ${this._input('url', 'url', form.url, URL_MAX)}
                        ${this._input('model', 'text', form.model, MODEL_MAX)}
                        <cayu-input control-id="cayu-ai-key" type="password" autocomplete="off" .maxlength="${KEY_MAX}" .label="${get('accessibility.ai.apiKey')}"
                            .hint="${get(form.hasKey ? 'accessibility.ai.keyStored' : 'accessibility.ai.keyHint')}" .value="${apiKey}"
                            @field-change="${(event) => store.dispatch(keyTyped(event.detail.value))}"></cayu-input>
                        ${form.hasKey ? html`
                            <div class="cayu-panel__actions">
                                <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}"
                                    @click="${() => this._save(null, true)}">${get('accessibility.ai.removeKey')}</button>
                            </div>` : ''}
                        ${this._checkbox('images', 'accessibility.ai.images', 'accessibility.ai.imagesHint')}
                        ${saved ? html`<p class="pf-banner pf-banner--success" role="status">${get('accessibility.ai.saved')}</p>` : ''}
                        <div class="pf-page__footer-actions">
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('accessibility.ai.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }

    _input(name, type, value, max) {
        const id = `cayu-ai-${name}`;
        return html`
            <cayu-input control-id="${id}" .type="${type}" .maxlength="${max}" autocomplete="off" .label="${get(`accessibility.ai.${name}`)}"
                .hint="${get(`accessibility.ai.${name}Hint`)}" .value="${value}" @field-change="${(event) => this._change(name, event.detail.value)}"></cayu-input>`;
    }

    _checkbox(name, labelKey, hintKey) {
        const id = `cayu-ai-${name}`;
        return html`
            <div class="pf-field">
                <label class="pf-checkbox">
                    <input class="pf-checkbox__input" type="checkbox" id="${id}" .checked="${this.state.form[name]}"
                        aria-describedby="${hintKey ? `${id}-hint` : ''}"
                        @change="${(event) => this._change(name, event.target.checked)}">
                    <span class="pf-checkbox__box" aria-hidden="true"></span>
                    <span class="pf-checkbox__label">${get(labelKey)}</span>
                </label>
                ${hintKey ? html`<p class="pf-hint" id="${id}-hint">${get(hintKey)}</p>` : ''}
            </div>`;
    }
}

customElements.define('cayu-ai-settings', AiSettingsSection);
