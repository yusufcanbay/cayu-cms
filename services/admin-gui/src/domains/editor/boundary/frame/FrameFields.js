import { fieldSchema, readValue } from '../../entity/EditorModel.js';
import { fieldLabel as nameOfField } from '../../entity/ComponentName.js';
import { icon } from '../../../../shared/icons.js';
import { pastePlain, pasteRich, shortcut } from '../../../../shared/utils/richText.js';
import { FIELD_KIND } from '../../../../shared/contracts.js';
import { isIban } from '../../../../shared/utils/iban.js';
import { TOOLBAR_HIDE_DELAY } from './frameTiming.js';

// the same rules as the server (ComponentValidator) — an empty field is allowed (the value is removed)
const RULES = {
    phone: (value) => /^\+?[0-9 ()/.-]{3,30}$/.test(value),
    email: (value) => /^[^@\s]{1,64}@[^@\s]{1,189}\.[^@\s]{2,}$/.test(value),
    iban: isIban,
};

function isValid(kind, value) {
    return !RULES[kind] || value === '' || RULES[kind](value);
}

/**
 * The fields of a block in the preview: texts typed in place (checked like the server does), icons, links, the target of a form, media.
 * Methods of FrameEditor (FrameEditor.js puts them on its prototype): this is the FrameEditor.
 */
export const fieldParts = {
    _prepareField(element, block, schema) {
        const path = element.dataset.cayuField;
        const field = fieldSchema(schema, path);
        if (field?.kind === FIELD_KIND.MEDIA) {
            this._prepareMedia(element, block, path, field.accept ?? 'image');
            return;
        }
        if (field?.kind === FIELD_KIND.FORM) {
            // placeholder of a form block without form: opens the settings to choose one
            const text = this.options.label('editor.chooseForm');
            element.dataset.label = text;
            element.classList.add('cayu-edit-media');
            this._actAsButton(element, text, () => this.options.onAction('settings', block.id));
            return;
        }
        if (field?.kind === FIELD_KIND.ICON) {
            this._prepareIcon(element, block, path);
            return;
        }
        if (!field || !['text', 'multiline', 'richtext', 'phone', 'email', 'iban'].includes(field.kind)) {
            return;
        }
        const { view, label } = this.options;
        const fieldName = path.split('.').pop();
        const fieldLabel = nameOfField(field, fieldName, label, document.documentElement.lang);
        element.setAttribute('contenteditable', field.kind === FIELD_KIND.RICHTEXT ? 'true' : 'plaintext-only');
        element.setAttribute('role', 'textbox');
        element.setAttribute('aria-label', fieldLabel);
        element.setAttribute('spellcheck', 'true');
        if (field.kind !== FIELD_KIND.TEXT) {
            element.setAttribute('aria-multiline', 'true');
        }
        element.dataset.placeholder = fieldLabel;
        element.classList.add('cayu-editable');

        // The easy-language view shows the normal text until it has its own — mark that it is borrowed
        if (readValue(block, schema, path, view) == null && readValue(block, schema, path, view, { fallback: true }) != null) {
            element.classList.add('cayu-borrowed');
            element.title = label('editor.borrowedText');
        }

        const singleLine = ['text', 'phone', 'email', 'iban'].includes(field.kind);
        element.addEventListener('keydown', (event) => {
            if (event.key === 'Enter' && singleLine) {
                event.preventDefault();
            }
        });
        // Pasting keeps paragraphs, lists, bold, links (and subheadings where allowed) — no Word formatting, no
        // foreign markup; plain texts get plain text
        element.addEventListener('paste', (event) => {
            if (field.kind === FIELD_KIND.RICHTEXT) {
                const headingTag = field.headings ? this._subheadingTag(element) : null;
                pasteRich(this.doc, event, { headingTag });
            } else {
                pastePlain(this.doc, event, singleLine);
            }
        });
        element.addEventListener('input', () => {
            element.classList.remove('cayu-borrowed', 'cayu-missing');
            const value = field.kind === FIELD_KIND.RICHTEXT
                ? element.innerHTML
                : singleLine ? element.innerText.replace(/\n/g, ' ').trim() : element.innerText;
            this._takeAwayMade(element, path);
            // a phone number, an e-mail address or an IBAN is only saved once it is one — until then the field says so
            const valid = isValid(field.kind, value);
            element.classList.toggle('cayu-invalid', !valid);
            element.setAttribute('aria-invalid', String(!valid));
            element.title = valid ? '' : label(`editor.invalid.${field.kind}`);
            if (valid) {
                this.options.onChange(block.id, path, value);
            }
        });
        if (field.kind === FIELD_KIND.RICHTEXT) {
            element.addEventListener('focus', () => this._showRichToolbar(element, field));
            // a click elsewhere in the same text: the toolbar comes along
            element.addEventListener('pointerup', (event) => setTimeout(() => this._placeRichToolbar(true, event.clientX)));
            element.addEventListener('blur', () => setTimeout(() => this._hideRichToolbarUnlessFocused(), TOOLBAR_HIDE_DELAY));
            // Ctrl/⌘ + B, I, K
            element.addEventListener('keydown', (event) => {
                const command = shortcut(event);
                if (command) {
                    event.preventDefault();
                    this._format(command);
                }
            });
        }
    },

    /** What the server made from the fields of the block (the QR code of a donation) no longer fits what is typed: said instead, until the preview is drawn anew. */
    _takeAwayMade(element, path) {
        const made = element.closest('[data-cayu-block]')?.querySelector('[data-cayu-made]');
        if (made?.dataset.cayuMade.split(' ').includes(path)) {
            made.textContent = this.options.label('editor.madeAnew');
        }
    },

    /** An icon shown in the page (button, card): a click opens the choice of icons right away. */
    _prepareIcon(element, block, path) {
        // no icon yet (only in the editor): a "+" in its place, shown when the entry is pointed at or in focus
        const empty = !element.querySelector('svg');
        const text = this.options.label(empty ? 'editor.addIcon' : 'editor.changeIcon');
        if (empty) {
            element.classList.add('cayu-edit-icon--empty');
            element.appendChild(this.doc.importNode(icon('plus', 20), true));
        }
        element.title = text;
        element.classList.add('cayu-edit-icon');
        this._actAsButton(element, text, () => this.options.onAction('icon', block.id, path));
    },

    /**
     * Where a link leads (button, link of a card): a 🔗 beside it opens the choice of a page or an address. Where there is
     * no link yet (an empty placeholder) a button adds one.
     */
    _prepareLink(element, block) {
        const path = element.dataset.cayuLink;
        const { label } = this.options;
        const button = this.doc.createElement('button');
        button.type = 'button';
        if (element.tagName === 'A') {
            button.className = 'cayu-edit-link';
            button.setAttribute('aria-label', label('editor.changeLink'));
            button.title = label('editor.changeLink');
            button.appendChild(this.doc.importNode(icon('link', 18), true));
            element.after(button);
        } else {
            button.className = 'cayu-edit-add';
            button.appendChild(this.doc.importNode(icon('link', 18), true));
            button.append(label('editor.addLink'));
            element.appendChild(button);
        }
        button.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('link', block.id, path);
        });
    },

    /**
     * Below a form shown in the page: where its answers go — the form's own recipient or one of its targets — and "Edit
     * form". Only admins choose and edit (the targets and forms are theirs); others see where the answers go, the choice
     * locked (the server checks it, too).
     */
    _prepareFormEdit(place, block) {
        const { label } = this.options;
        const form = (this.options.forms ?? []).find(candidate => candidate.id === place.dataset.cayuFormEdit);
        const targets = form?.targets ?? [];
        const current = block.data?.target ?? '';
        const choice = targets.length > 0 || current;
        if (choice) {
            place.appendChild(this._formTargetChoice(block, form, targets, current));
        }
        if (!this.options.menu) {
            if (!choice) {
                place.remove();
            }
            return;
        }
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-add';
        button.appendChild(this.doc.importNode(icon('pencil', 18), true));
        button.append(label('editor.editForm'));
        place.appendChild(button);
        button.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('edit-form', block.id, place.dataset.cayuFormEdit);
        });
    },

    /** "Answers go to: [the form's own ▾ | a target]" — locked for everybody but admins. */
    _formTargetChoice(block, form, targets, current) {
        const { label } = this.options;
        const id = `cayu-form-target-${block.id}`;
        const wrap = this.doc.createElement('span');
        wrap.className = 'cayu-edit-form-target';
        const text = this.doc.createElement('label');
        text.htmlFor = id;
        text.textContent = label('editor.formTarget.label');
        const select = this.doc.createElement('select');
        select.id = id;
        select.className = 'cayu-edit-form-target__select';
        const choices = [['', label('editor.formTarget.own', { recipient: form?.recipientEmail ?? '' })],
            ...targets.map(target => [target.id, target.name])];
        if (current && !targets.some(target => target.id === current)) {
            choices.push([current, label('editor.formTarget.gone')]);
        }
        for (const [value, name] of choices) {
            const option = this.doc.createElement('option');
            option.value = value;
            option.textContent = name;
            option.selected = value === current;
            select.appendChild(option);
        }
        wrap.append(text, select);
        if (!this.options.menu) {
            select.disabled = true;
            const hint = this.doc.createElement('span');
            hint.id = `${id}-hint`;
            hint.className = 'cayu-edit-form-target__hint';
            hint.textContent = label('editor.formTarget.adminOnly');
            select.setAttribute('aria-describedby', hint.id);
            wrap.appendChild(hint);
            return wrap;
        }
        select.addEventListener('click', (event) => event.stopPropagation());
        select.addEventListener('change', () => this.options.onChange(block.id, 'target', select.value || null));
        return wrap;
    },

    /** Images (or the placeholder of an image or video) open the chooser — by click, Enter or Space. */
    _prepareMedia(element, block, path, kind) {
        const { label } = this.options;
        const text = label(element.tagName === 'IMG' ? 'editor.changeImage' : `editor.chooseMedia.${kind}`);
        element.dataset.label = text;
        element.classList.add('cayu-edit-media');
        this._actAsButton(element, text, () => this.options.onAction('media', block.id, path));
    },
};
