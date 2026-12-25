import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { choiceOptions, choiceValue, readValue } from '../entity/EditorModel.js';
import { fieldLabel } from '../entity/ComponentName.js';
import '../../../shared/components/Combobox.js';
import { iconField } from '../../../shared/components/IconDialog.js';
import { FIELD_KIND, MEDIA_KIND } from '../../../shared/contracts.js';
import { addressControl, categoriesControl, linkControl, postsControl, slider } from './BlockChoosers.js';

/*
 * One control of the side panel of a component (BlockPanel.js), by the kind of its field: media, link, icon, posts,
 * address, form, yes/no, choice, a number in steps, else an input. ctx: see BlockPanel.js.
 */

/** A searchable choice with this many entries or more gets a field to search in instead of a long list. */
const SEARCH_FROM = 10;

const INPUT_TYPES = { email: 'email', phone: 'tel', time: 'time', date: 'date', number: 'number', text: 'text', multiline: 'text' };

export function fieldId(blockId, path) {
    return `cayu-field-${blockId}-${path.replace(/[^A-Za-z0-9]/g, '-')}`;
}

function choiceLabel(name, value) {
    const key = `choices.${name}.${value}`;
    const text = get(key);
    return text === `[${key}]` ? String(value) : text;
}

/** The text of a field — a block may say it its own way (blockFields.events.from), else the one for all blocks. */
function ownText(group, type, name, fallbackKey) {
    const own = `${group}.${type}.${name}`;
    const text = get(own);
    if (text !== `[${own}]`) {
        return text;
    }
    return fallbackKey ? get(fallbackKey) : null;
}

export function control(ctx, path, name, field) {
    const { block, schema, view } = ctx;
    const id = fieldId(block.id, path);
    const value = readValue(block, schema, path, view);
    const label = field.label ? fieldLabel(field, name, get, document.documentElement.lang) : ownText('blockFields', block.type, name, `fields.${name}`);
    const hintId = `${id}-hint`;
    const hintKey = ['alt', 'captions', 'map', 'decorative', 'hideHeading', 'imageWidth'].includes(name)
        ? `fieldHints.${name}` : `fieldHints.${field.kind}`;
    const ownHint = ownText('blockFieldHints', block.type, name, null);
    const hint = ownHint ?? get(hintKey);
    const hasHint = ownHint !== null || hint !== `[${hintKey}]`;
    // into the draft in the store (options: one of the block's design options)
    const set = (newValue) => ctx.onValue(path, newValue, ctx.options === true);

    if (field.kind === FIELD_KIND.MEDIA) {
        const kind = field.accept ?? MEDIA_KIND.IMAGE;
        const chosen = value ? (ctx.media ?? []).find(media => media.id === value) : null;
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="${id}-label">
                    ${label}${field.translatable ? html` <span class="cayu-view-tag">${view.toUpperCase()}</span>` : ''}
                </span>
                ${hasHint ? html`<span class="pf-hint" id="${hintId}">${hint}</span>` : ''}
                ${value && kind === MEDIA_KIND.IMAGE ? html`<img class="cayu-panel__thumb" src="/api/admin/media/${value}/file?w=480" alt="">` : ''}
                ${value && kind !== MEDIA_KIND.IMAGE ? html`<span class="cayu-panel__file">${chosen?.fileName ?? ''}</span>` : ''}
                <div class="cayu-panel__actions">
                    <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="${id}-label${hasHint ? ` ${hintId}` : ''}"
                        @click="${() => ctx.onChooseImage(path)}">${kind === MEDIA_KIND.MAP
                            ? get(value ? 'editor.updateMap' : 'editor.chooseMedia.map')
                            : get(value ? 'editor.change' : 'editor.choose')}</button>
                    ${value ? html`<button type="button" class="pf-btn pf-btn--text" aria-describedby="${id}-label"
                        @click="${() => set(null)}">${get('editor.remove')}</button>` : ''}
                </div>
            </div>`;
    }
    // where the answers of a form go: chosen below the form in the page, not here
    if (field.kind === FIELD_KIND.TARGET) {
        return '';
    }
    if (field.kind === FIELD_KIND.URL) {
        return linkControl(ctx, id, label, field, value, set);
    }
    if (field.kind === FIELD_KIND.ICON) {
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="${id}-label">${label}</span>
                ${iconField({ labelId: `${id}-label`, set: ctx.icons, value, onChange: set })}
            </div>`;
    }
    if (field.kind === FIELD_KIND.CATEGORIES) {
        return categoriesControl(ctx, id, label, hasHint ? hint : null, value ?? [], set);
    }
    if (field.kind === FIELD_KIND.POSTS) {
        return postsControl(ctx, id, label, value ?? [], set);
    }
    if (field.kind === FIELD_KIND.ADDRESS) {
        return addressControl(ctx, id, value, set);
    }
    if (field.kind === FIELD_KIND.FORM) {
        const forms = ctx.forms ?? [];
        return html`
            <cayu-select control-id="${id}" .label="${label}" .hint="${forms.length === 0 ? get('editor.noForms') : ''}" .value="${value ?? ''}"
                .options="${[{ value: '', label: '—' }, ...forms.map(form => ({ value: form.id, label: form.name }))]}"
                @field-change="${(event) => set(event.detail.value || null)}"></cayu-select>`;
    }
    if (field.kind === FIELD_KIND.BOOLEAN) {
        return html`
            <cayu-checkbox control-id="${id}" .label="${label}" .hint="${hasHint ? hint : ''}" .checked="${value === true}"
                @field-change="${(event) => set(event.detail.value ? true : null)}"></cayu-checkbox>`;
    }
    if (field.kind === FIELD_KIND.CHOICE) {
        const current = value ?? field.default ?? null;
        const options = choiceOptions(field, ctx.view, (choice) => choiceLabel(name, choice));
        if (!field.required && field.default == null) {
            options.unshift({ value: '', label: '—' });
        }
        const chosen = field.choices.findIndex(choice => choiceValue(choice) === current);
        const picked = (text) => set(text === '' ? null : choiceValue(field.choices[Number(text)]));
        if (field.searchable && field.choices.length >= SEARCH_FROM) {
            return html`
                <div class="pf-field">
                    <span class="pf-field__label" id="${id}-label">${label}</span>
                    <cayu-combobox .options="${options}" .value="${chosen < 0 ? '' : String(chosen)}" .label="${label}" .emptyText="${get('editor.noMatch')}"
                        @combobox-change="${(event) => picked(event.detail.value)}"></cayu-combobox>
                </div>`;
        }
        return html`
            <cayu-select control-id="${id}" .label="${label}" .value="${chosen < 0 ? '' : String(chosen)}" .options="${options}"
                @field-change="${(event) => picked(event.detail.value)}"></cayu-select>`;
    }
    if (field.kind === FIELD_KIND.NUMBER && field.step) {
        return slider({ id, label, hintId, hint: hasHint ? hint : null, unitKey: `fieldUnits.${name}`, field, current: value ?? field.default ?? field.min, set });
    }
    const type = INPUT_TYPES[field.kind] ?? 'text';
    // a number field keeps a number; emptied it is removed like a text
    const typed = (text) => {
        if (field.kind === FIELD_KIND.NUMBER && text !== '') {
            return Number(text);
        }
        return text;
    };
    return html`
        <cayu-input control-id="${id}" type="${type}" autocomplete="off" .hint="${hasHint ? hint : ''}" .value="${value ?? ''}"
            .label="${html`${label}${field.translatable ? html` <span class="cayu-view-tag">${view.toUpperCase()}</span>` : ''}`}"
            @field-commit="${(event) => set(typed(event.detail.value))}"></cayu-input>`;
}
