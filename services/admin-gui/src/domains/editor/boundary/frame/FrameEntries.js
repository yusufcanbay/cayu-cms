import { fieldSchema, readValue } from '../../entity/EditorModel.js';
import { icon } from '../../../../shared/icons.js';
import { attachResize } from './ResizeHandle.js';
import { attachCrop, CENTER, MIN_ZOOM } from './CropHandle.js';
import { CROP_FIELD } from '../../../../shared/contracts.js';

/** Components whose entries stand side by side: their arrows point left and right. */
const SIDE_BY_SIDE = new Set(['cards', 'team', 'gallery', 'logos']);

/**
 * The entries of a block in the preview: entries typed in the page, list items opened in a dialog, stars, and the handles for size and crop.
 * Methods of FrameEditor (FrameEditor.js puts them on its prototype): this is the FrameEditor.
 */
export const entryParts = {
    /** An entry whose texts are typed in the page (a question of the FAQ): small buttons to move it and remove it. */
    _prepareEntry(entry, block, index, count) {
        const path = entry.dataset.cayuEntry;
        const { label } = this.options;
        entry.classList.add('cayu-edit-entry');
        const tools = this.doc.createElement('span');
        tools.className = 'cayu-edit-entry__tools';
        // side by side (cards, team, gallery): earlier is to the left, later to the right
        const sideBySide = SIDE_BY_SIDE.has(block.type);
        for (const [action, iconName, enabled] of [['entry-up', sideBySide ? 'arrow-left' : 'arrow-up', index > 0],
            ['entry-down', sideBySide ? 'arrow-right' : 'arrow-down', index < count - 1], ['entry-remove', 'x', true]]) {
            const button = this.doc.createElement('button');
            button.type = 'button';
            button.className = 'cayu-edit-entry__button';
            button.disabled = !enabled;
            button.setAttribute('aria-label', label(`editor.inlineEntry.${block.type}.${action.replace('entry-', '')}`, { number: index + 1 }));
            button.title = button.getAttribute('aria-label');
            button.appendChild(this.doc.importNode(icon(iconName, 16), true));
            button.addEventListener('click', (event) => {
                event.preventDefault();
                event.stopPropagation();
                this.options.onAction(action, block.id, path);
            });
            tools.appendChild(button);
        }
        entry.prepend(tools);
    },

    /** Below such a list: a button that adds an empty entry — its first text gets the cursor. */
    _prepareEntryAdd(place, block) {
        const list = place.dataset.cayuEntryAdd;
        const text = this.options.label(`editor.inlineEntry.${block.type}.add`);
        this._addButton(place, text, () => this.options.onAction('entry-add', block.id, list));
    },

    /** The cursor into the first text of an entry (e.g. the new question). */
    focusEntry(blockId, path) {
        this.doc?.querySelector(`[data-cayu-block="${blockId}"] [data-cayu-entry="${path}"] [contenteditable]`)?.focus();
    },

    /**
     * An entry of a list shown in the page (a row of the opening hours): a click on it — or on its pencil, for the
     * keyboard — opens its fields in a dialog.
     */
    _prepareItem(item, block) {
        const path = item.dataset.cayuItem;
        const name = item.textContent.replace(/\s+/g, ' ').trim();
        const text = this.options.label('editor.item.edit', { name });
        item.classList.add('cayu-edit-item');
        item.title = text;
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-item__button';
        button.setAttribute('aria-label', text);
        button.appendChild(this.doc.importNode(icon('pencil', 18), true));
        (item.lastElementChild ?? item).appendChild(button);
        item.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('item', block.id, path);
        });
    },

    /** Something a block only shows — a date of the calendar (ticket #32), a note of the pinboard (#55): a click opens it in its own dialog. */
    _prepareOwned(item, block, action, id) {
        const name = item.textContent.replace(/\s+/g, ' ').trim();
        const text = this.options.label('editor.item.edit', { name });
        item.classList.add('cayu-edit-item');
        item.title = text;
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-item__button';
        button.setAttribute('aria-label', text);
        button.appendChild(this.doc.importNode(icon('pencil', 18), true));
        (item.lastElementChild ?? item).appendChild(button);
        item.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction(action, block.id, id);
        });
    },

    /** The bin of a note, beside its pencil: the note itself is deleted (after asking), not the pinboard. */
    _prepareNoteRemove(item, block) {
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-item__button';
        button.setAttribute('aria-label', this.options.label('pinboard.removeOf', { title: item.querySelector('h2, h3').textContent.trim() }));
        button.title = button.getAttribute('aria-label');
        button.appendChild(this.doc.importNode(icon('trash', 18), true));
        (item.lastElementChild ?? item).appendChild(button);
        button.addEventListener('click', (event) => {
            event.preventDefault();
            // not the click on the note, which opens it
            event.stopPropagation();
            this.options.onAction('pinboard-note-remove', block.id, item.dataset.cayuPinboardNote);
        });
    },

    /** Below such a block: a button that makes a new date in the calendar or a new note on the pinboard. */
    _prepareOwnedAdd(place, block, action, labelKey) {
        this._addButton(place, this.options.label(labelKey), () => this.options.onAction(action, block.id, null));
    },

    /** Below a list shown in the page: a button that adds an entry and opens it. */
    _prepareItemAdd(place, block) {
        const list = place.dataset.cayuItemAdd;
        const text = this.options.label(`editor.item.add.${list}`);
        this._addButton(place, text, () => this.options.onAction('item-add', block.id, list));
    },

    /**
     * Stars of a rating: a click on a star sets that many, on the current one again clears the rating. For the keyboard
     * a slider (arrow keys, Home/End, Delete clears).
     */
    _prepareRating(stars, block) {
        const name = stars.dataset.cayuRating;
        const { label } = this.options;
        const icons = [...stars.querySelectorAll('svg')];
        let value = Number(block.data?.[name] ?? 0);
        stars.removeAttribute('aria-hidden');
        stars.setAttribute('role', 'slider');
        stars.setAttribute('tabindex', '0');
        stars.setAttribute('aria-label', label(`fields.${name}`));
        stars.setAttribute('aria-valuemin', '0');
        stars.setAttribute('aria-valuemax', String(icons.length));
        stars.classList.add('cayu-edit-rating');
        const show = (next) => {
            value = Math.max(0, Math.min(icons.length, next));
            icons.forEach((icon, index) => icon.classList.toggle('cayu-quote__star--empty', index >= value));
            stars.setAttribute('aria-valuenow', String(value));
            stars.setAttribute('aria-valuetext', label('editor.rating', { count: value }));
            this.options.onChange(block.id, name, value || null);
        };
        stars.setAttribute('aria-valuenow', String(value));
        stars.setAttribute('aria-valuetext', label('editor.rating', { count: value }));
        stars.addEventListener('click', (event) => {
            const icon = event.target.closest('svg');
            if (icon) {
                const chosen = icons.indexOf(icon) + 1;
                show(chosen === value ? 0 : chosen);
            }
        });
        stars.addEventListener('keydown', (event) => {
            const next = { ArrowRight: value + 1, ArrowUp: value + 1, ArrowLeft: value - 1, ArrowDown: value - 1,
                Home: 1, End: icons.length, Delete: 0, Backspace: 0 }[event.key];
            if (next !== undefined) {
                event.preventDefault();
                show(next);
            }
        });
    },

    /** An element whose width is a number option gets a handle to drag it (ResizeHandle.js). */
    _prepareResize(element, target, block, schema) {
        const name = target.dataset.cayuResize;
        const field = schema.options?.[name];
        if (!field?.step) {
            return;
        }
        const { label } = this.options;
        attachResize(this.doc, element, target, {
            value: block.options?.[name] ?? field.default,
            min: field.min,
            max: field.max,
            step: field.step,
            label: label(`fields.${name}`),
            valueText: (value) => label(`fieldUnits.${name}`, { value }),
            onCommit: (value) => this.options.onOption(block.id, name, value),
        });
    },

    /**
     * An image whose section can be chosen: dragged to move it, zoomed below it (CropHandle.js). The middle of the
     * whole image is not saved — the fields stay empty.
     */
    _prepareCrop(image, block, schema) {
        const path = image.dataset.cayuCrop;
        if (!fieldSchema(schema, `${path}${CROP_FIELD.CROP_ZOOM}`)) {
            return;
        }
        const { view, label } = this.options;
        const read = (part, fallback) => Number(readValue(block, schema, `${path}${part}`, view) ?? fallback);
        attachCrop(this.doc, image, {
            value: { x: read(CROP_FIELD.CROP_X, CENTER), y: read(CROP_FIELD.CROP_Y, CENTER), zoom: read(CROP_FIELD.CROP_ZOOM, MIN_ZOOM) },
            label,
            onCommit: ({ x: cropX, y: cropY, zoom }) => {
                const whole = cropX === CENTER && cropY === CENTER && zoom === MIN_ZOOM;
                this.options.onChange(block.id, `${path}${CROP_FIELD.CROP_X}`, whole ? null : cropX);
                this.options.onChange(block.id, `${path}${CROP_FIELD.CROP_Y}`, whole ? null : cropY);
                this.options.onChange(block.id, `${path}${CROP_FIELD.CROP_ZOOM}`, whole ? null : zoom);
            },
        });
    },
};
