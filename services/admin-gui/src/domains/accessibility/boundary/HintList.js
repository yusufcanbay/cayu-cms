import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { hintWord } from '../entity/AccessibilityModel.js';

/** A hint as people read it: what (title), why it matters, what is better. */
export function describeHint(hint) {
    const values = { text: hint.text, ...(hint.values ?? {}) };
    return {
        title: get(`accessibility.rules.${hint.rule}.title`, values),
        why: get(`accessibility.rules.${hint.rule}.why`, values),
        better: get(`accessibility.rules.${hint.rule}.better`, values),
    };
}

/** A hint in one sentence, e.g. beside its block in the editor: what — why it matters, what is better. */
export function hintSentence(hint) {
    const text = describeHint(hint);
    return `${text.title} — ${text.why} ${text.better}`;
}

/**
 * Hints as a list: what, why it matters, what is better — and a way to the place. show(hint) gives the button or link
 * that leads there (the dialog closes and the editor selects the block; the overview opens the editor). With
 * ignore(hint), a hint about a word of the lists ("hier", "Bild") offers "do not report on this website any more".
 */
export function hintList(hints, show, ignore = null) {
    return html`
        <ul class="cayu-hints">
            ${hints.map((hint) => {
                const text = describeHint(hint);
                return html`
                    <li class="cayu-hints__item">
                        <div class="cayu-hints__text">
                            <p class="cayu-hints__title">${text.title}</p>
                            <p class="cayu-hints__why">${text.why} ${text.better}</p>
                        </div>
                        <div class="cayu-hints__actions">
                            ${show(hint)}
                            ${ignore && hintWord(hint) ? html`
                                <button type="button" class="pf-btn pf-btn--text cayu-hints__show"
                                    aria-label="${get('accessibility.ignoreWordLabel', { word: hintWord(hint) })}"
                                    @click="${() => ignore(hint)}">${get('accessibility.ignoreWord')}</button>` : ''}
                        </div>
                    </li>`;
            })}
        </ul>`;
}

/** "DE", "DE Leichte Sprache" — the view a hint is about. */
export function viewName(view) {
    const [language] = view.split('-');
    return view.endsWith('-x-easy') ? `${language.toUpperCase()} ${get('views.easy')}` : language.toUpperCase();
}

/** Address of a page as people see it: "/kontakt/", the home page "/". */
export function pagePath(slug) {
    return slug ? `/${slug}/` : '/';
}
