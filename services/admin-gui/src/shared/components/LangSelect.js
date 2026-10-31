import { html } from '../../libs/lit-html.js';
import { translateConfig } from '../../libs/lit-translate.js';
import { get, listenForLangChanged, useLanguage } from '../../App.js';
import { icon } from '../icons.js';
import MenuButton from './MenuButton.js';

// Languages of the admin itself; each name in its own language (no translation needed)
const LANGUAGES = [
    { value: 'de', label: 'Deutsch' },
    { value: 'en', label: 'English' },
];

/*
 * Language menu of the admin in the top bar: button "DE ▾", list below it.
 */
class LangSelect extends MenuButton {
    connectedCallback() {
        // translations load asynchronously — render again once they are there
        this._removeLangListener = listenForLangChanged(() => this.update());
        super.connectedCallback();
    }

    disconnectedCallback() {
        this._removeLangListener?.();
        super.disconnectedCallback();
    }

    get value() {
        return translateConfig.lang || 'de';
    }

    _select(value) {
        useLanguage(value);
        this.close();
    }

    view(open) {
        const current = LANGUAGES.find(language => language.value === this.value) ?? LANGUAGES[0];
        return html`
            <div class="pf-menu-anchor">
                <button class="pf-menu-trigger" aria-haspopup="menu" aria-expanded="${open}"
                    title="${current.label}"
                    @click="${(event) => this.toggle(event)}">
                    ${icon('world', 18)}
                    <span class="pf-visually-hidden">${get('common.adminLanguage')}: </span>
                    <span>${current.value.toUpperCase()}</span>
                    ${icon('chevron-down', 16)}
                </button>
                ${open ? html`
                    <ul class="pf-menu" role="menu">
                        ${LANGUAGES.map(lang => html`
                            <li role="none">
                                <button class="pf-menu__item ${lang.value === current.value ? 'pf-menu__item--active' : ''}"
                                    role="menuitemradio" aria-checked="${lang.value === current.value}" lang="${lang.value}"
                                    @click="${() => this._select(lang.value)}">
                                    <span>${lang.label}</span>
                                </button>
                            </li>
                        `)}
                    </ul>
                ` : ''}
            </div>
        `;
    }
}

customElements.define('cayu-lang-select', LangSelect);
