import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { AI_PRESETS, loadAiSettings, saveAiSettings } from '../control/AiControl.js';

const PROVIDERS = ['mistral', 'ollama', 'openai', 'anthropic', 'custom'];

/**
 * The AI check (admins): off by default. Switched on, a page goes to the chosen service when someone asks for it —
 * the section says plainly what leaves the website and that a contract (AVV) is needed with a service on the internet.
 */
class AiSettingsSection extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, form: null, apiKey: '', saving: false, saved: false, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        loadAiSettings()
            .then(settings => this._set({ loading: false, form: { ...settings, url: settings.url ?? '', model: settings.model ?? '' } }))
            .catch(() => this._set({ loading: false, error: get('errors.load') }));
    }

    _provider(provider) {
        const preset = AI_PRESETS[provider];
        this._set({ form: { ...this.state.form, provider, url: preset.url, model: preset.model }, saved: false });
    }

    _change(name, value) {
        this._set({ form: { ...this.state.form, [name]: value }, saved: false });
    }

    async _save(event, removeKey = false) {
        event?.preventDefault();
        const { form, apiKey } = this.state;
        this._set({ saving: true, error: null, saved: false });
        try {
            const saved = await saveAiSettings({ ...form, apiKey: removeKey ? '' : (apiKey || null) });
            this._set({ saving: false, saved: true, apiKey: '', form: { ...saved, url: saved.url ?? '', model: saved.model ?? '' } });
        } catch (err) {
            this._set({ saving: false, error: errorText(err) });
        }
    }

    view() {
        const { loading, form, apiKey, saving, saved, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-ai-title">
                <h2 class="pf-section__title" id="cayu-ai-title">${get('accessibility.ai.title')}</h2>
                <p class="pf-hint">${get('accessibility.ai.intro')}</p>
                <p class="pf-banner pf-banner--warning">${get('accessibility.ai.warning')}</p>
                ${errorBanner(error)}
                ${loading || !form ? '' : html`
                    <form class="cayu-ai-settings" @submit="${(event) => this._save(event)}" novalidate>
                        ${this._checkbox('enabled', 'accessibility.ai.enabled', null)}
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-ai-provider">${get('accessibility.ai.provider')}</label>
                            <p class="pf-hint" id="cayu-ai-provider-hint">${get(`accessibility.ai.providerHints.${form.provider}`)}</p>
                            <select class="pf-input pf-input--select" id="cayu-ai-provider" aria-describedby="cayu-ai-provider-hint"
                                @change="${(event) => this._provider(event.target.value)}">
                                ${PROVIDERS.map(provider => html`
                                    <option value="${provider}" ?selected="${form.provider === provider}">${get(`accessibility.ai.providers.${provider}`)}</option>`)}
                            </select>
                        </div>
                        ${this._input('url', 'url', form.url, 1000)}
                        ${this._input('model', 'text', form.model, 100)}
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-ai-key">${get('accessibility.ai.apiKey')}</label>
                            <p class="pf-hint" id="cayu-ai-key-hint">${get(form.hasKey ? 'accessibility.ai.keyStored' : 'accessibility.ai.keyHint')}</p>
                            <input class="pf-input" id="cayu-ai-key" type="password" autocomplete="off" maxlength="500"
                                aria-describedby="cayu-ai-key-hint" .value="${apiKey}"
                                @input="${(event) => this._set({ apiKey: event.target.value, saved: false })}">
                            ${form.hasKey ? html`
                                <div class="cayu-panel__actions">
                                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}"
                                        @click="${() => this._save(null, true)}">${get('accessibility.ai.removeKey')}</button>
                                </div>` : ''}
                        </div>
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
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${get(`accessibility.ai.${name}`)}</label>
                <p class="pf-hint" id="${id}-hint">${get(`accessibility.ai.${name}Hint`)}</p>
                <input class="pf-input" id="${id}" type="${type}" maxlength="${max}" autocomplete="off" aria-describedby="${id}-hint"
                    .value="${value}" @input="${(event) => this._change(name, event.target.value)}">
            </div>`;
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
