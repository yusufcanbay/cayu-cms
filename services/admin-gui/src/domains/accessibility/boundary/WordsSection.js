import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { languageName } from '../../../shared/utils/views.js';
import { loadWords, saveWords } from '../control/AccessibilityControl.js';
import { WORD_KIND } from '../../../shared/contracts.js';

const KINDS = Object.values(WORD_KIND);

/** Lines of a text field → words (empty lines left out). */
const lines = (text) => text.split('\n').map(line => line.trim()).filter(line => line.length > 0);

/**
 * Own words of the checks (admins), one card per language of the website: what CaYu knows (folded away), what the
 * website adds, what it does not want to hear about. After saving, the page checks again (event cayu-words-saved).
 */
class WordsSection extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, languages: [], saving: null, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this.reload();
    }

    /** Again from the server — e.g. after a word was ignored at a hint. */
    async reload() {
        try {
            const languages = await loadWords();
            this._set({ loading: false, languages });
        } catch {
            this._set({ loading: false, error: get('errors.load') });
        }
    }

    async _save(event, language) {
        event.preventDefault();
        const form = event.target;
        const list = (kind, part) => lines(form.elements[`${kind}-${part}`].value);
        const words = { language };
        KINDS.forEach(kind => { words[kind] = { add: list(kind, 'add'), ignore: list(kind, 'ignore') }; });
        this._set({ saving: language, message: null, error: null });
        try {
            const saved = await saveWords(words);
            const languages = this.state.languages.map(found => found.language === language ? saved : found);
            this._set({ saving: null, languages, message: get('accessibility.words.saved', { language: languageName(language) }) });
            this.dispatchEvent(new CustomEvent('cayu-words-saved', { bubbles: true }));
        } catch (err) {
            this._set({ saving: null, error: errorText(err) });
        }
    }

    view() {
        const { loading, languages, message, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-words-title">
                <h2 class="pf-section__title" id="cayu-words-title">${get('accessibility.words.title')}</h2>
                <p class="pf-hint">${get('accessibility.words.intro')}</p>
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}
                ${loading ? '' : languages.map(words => this._language(words))}
            </section>`;
    }

    _language(words) {
        const language = words.language;
        const name = languageName(language);
        return html`
            <form class="pf-section" aria-label="${name}" @submit="${(event) => this._save(event, language)}">
                <h3 class="cayu-hints__view">${name}</h3>
                <div class="cayu-words__lists">
                    ${KINDS.map(kind => this._list(language, kind, words[kind]))}
                </div>
                <div class="pf-section__actions">
                    <button type="submit" class="pf-btn pf-btn--tonal" ?disabled="${this.state.saving === language}">
                        ${get('accessibility.words.save', { language: name })}</button>
                </div>
            </form>`;
    }

    _list(language, kind, list) {
        const id = `cayu-words-${language}-${kind}`;
        return html`
            <fieldset class="cayu-words__list">
                <legend class="cayu-words__legend">${get(`accessibility.words.${kind}`)}</legend>
                <details>
                    <summary>${get('accessibility.words.known', { count: list.defaults.length })}</summary>
                    <p class="cayu-words__known">${list.defaults.join(', ')}</p>
                </details>
                <div class="pf-field">
                    <label class="pf-field__label" for="${id}-add">${get('accessibility.words.add')}</label>
                    <textarea class="pf-input pf-input--textarea" id="${id}-add" name="${kind}-add" rows="3"
                        aria-describedby="${id}-hint" .value="${list.add.join('\n')}"></textarea>
                </div>
                <div class="pf-field">
                    <label class="pf-field__label" for="${id}-ignore">${get('accessibility.words.ignore')}</label>
                    <textarea class="pf-input pf-input--textarea" id="${id}-ignore" name="${kind}-ignore" rows="3"
                        aria-describedby="${id}-hint" .value="${list.ignore.join('\n')}"></textarea>
                </div>
                <p class="pf-hint" id="${id}-hint">${get('accessibility.words.perLine')}</p>
            </fieldset>`;
    }
}

customElements.define('cayu-accessibility-words', WordsSection);
