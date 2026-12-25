import { get } from '../../App.js';
import { createRichToolbar, pasteRich, runCommand, shortcut, updateToolbar } from '../utils/richText.js';
import { linkDialog } from './PromptDialog.js';

/**
 * Formatted text in the admin (e.g. the note of a form) — the same small editor as in the page editor: toolbar
 * (bold, italic, lists, link) above an editable area. Fires "rich-change" with detail.html; the server sanitizes it.
 * Attributes: labelledby, describedby (ids of the label and a hint). Property chooseLink(current): where a link leads
 * (e.g. richTextLinkDialog with the pages of the website) — without it the address is typed.
 */
class RichTextField extends HTMLElement {
    constructor() {
        super();
        this._onSelection = () => {
            if (this.contains(document.activeElement)) {
                updateToolbar(document, this._toolbar);
            }
        };
    }

    connectedCallback() {
        // each time it is put into the page: taken out it stops listening
        document.addEventListener('selectionchange', this._onSelection);
        if (!this._area) {
            this._build();
        }
    }

    _build() {
        this.classList.add('cayu-rich-text');
        this._area = document.createElement('div');
        this._area.className = 'cayu-rich-text__area';
        this._area.contentEditable = 'true';
        this._area.setAttribute('role', 'textbox');
        this._area.setAttribute('aria-multiline', 'true');
        for (const name of ['labelledby', 'describedby']) {
            if (this.getAttribute(name)) {
                this._area.setAttribute(`aria-${name}`, this.getAttribute(name));
            }
        }
        this._toolbar = createRichToolbar(document, (key) => get(key), (command) => this._run(command));
        this.append(this._toolbar, this._area);
        this._area.innerHTML = this._value ?? '';

        this._area.addEventListener('focus', () => {
            // new lines become paragraphs (what the server keeps), not divs
            document.execCommand('defaultParagraphSeparator', false, 'p');
            updateToolbar(document, this._toolbar);
        });
        this._area.addEventListener('paste', (event) => pasteRich(document, event));
        this._area.addEventListener('keydown', (event) => {
            const command = shortcut(event);
            if (command) {
                event.preventDefault();
                this._run(command);
            }
        });
        this._area.addEventListener('input', () => {
            this._value = this._area.innerHTML;
            this.dispatchEvent(new CustomEvent('rich-change', { detail: { html: this._value }, bubbles: true }));
        });
    }

    disconnectedCallback() {
        document.removeEventListener('selectionchange', this._onSelection);
    }

    /** Set from outside (e.g. another language) — not while typing, the cursor would jump. */
    set value(html) {
        this._value = html ?? '';
        if (this._area && this._area.innerHTML !== this._value && !this._area.contains(document.activeElement)) {
            this._area.innerHTML = this._value;
        }
    }

    get value() {
        return this._value ?? '';
    }

    async _run(command) {
        const choose = this.chooseLink ?? ((current) => linkDialog(current));
        await runCommand(document, this._area, command, choose);
        updateToolbar(document, this._toolbar);
    }
}

customElements.define('cayu-rich-text', RichTextField);

/** Shows formatted text from the server (already sanitized there), e.g. in a preview. */
class HtmlText extends HTMLElement {
    set html(value) {
        this.innerHTML = value ?? '';
    }
}

customElements.define('cayu-html', HtmlText);
