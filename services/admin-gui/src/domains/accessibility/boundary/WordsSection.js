import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { languageName } from '../../../shared/utils/views.js';
import { openWords, saveWordsOf } from '../control/AccessibilityRequests.js';
import { wordsTyped } from '../entity/AccessibilitySlice.js';
import { WORD_KIND } from '../../../shared/contracts.js';

const KINDS = Object.values(WORD_KIND);

/** Lines shown in each text field of words (it grows with the text). */
const WORD_ROWS = 3;

/**
 * Own words of the checks (admins), one card per language of the website: what CaYu knows (folded away), what the
 * website adds, what it does not want to hear about. After saving, the page checks again. As typed in the store
 * (entity/AccessibilitySlice.js: wordDrafts).
 */
class WordsSection extends BaseElement {
    extractState(state) {
        return { ...state.accessibility.words, drafts: state.accessibility.wordDrafts };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openWords());
    }

    _save(event, language) {
        event.preventDefault();
        store.dispatch(saveWordsOf(language));
    }

    view() {
        const { loading, languages, message, error } = this.state;
        let notice = null;
        if (message) {
            notice = get(message.key, { language: languageName(message.values.language) });
        }
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-words-title">
                <h2 class="pf-section__title" id="cayu-words-title">${get('accessibility.words.title')}</h2>
                <p class="pf-hint">${get('accessibility.words.intro')}</p>
                <cayu-notice .message="${notice}"></cayu-notice>
                ${errorBanner(infoText(error))}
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

    _field(language, kind, part) {
        const id = `cayu-words-${language}-${kind}`;
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}-${part}">${get(`accessibility.words.${part}`)}</label>
                <textarea class="pf-input pf-input--textarea" id="${id}-${part}" name="${kind}-${part}" rows="${WORD_ROWS}"
                    aria-describedby="${id}-hint" .value="${this.state.drafts[language][kind][part]}"
                    @input="${(event) => store.dispatch(wordsTyped({ language, kind, part, text: event.target.value }))}"></textarea>
            </div>`;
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
                ${this._field(language, kind, 'add')}
                ${this._field(language, kind, 'ignore')}
                <p class="pf-hint" id="${id}-hint">${get('accessibility.words.perLine')}</p>
            </fieldset>`;
    }
}

customElements.define('cayu-accessibility-words', WordsSection);
