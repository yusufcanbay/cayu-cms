import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { readValue } from '../entity/EditorModel.js';
import { iconField } from '../../../shared/components/IconDialog.js';
import { FIELD_KIND, MEDIA_KIND } from '../../../shared/contracts.js';
import { addressControl, linkControl, postsControl, slider } from './BlockChoosers.js';

/*
 * One control of the side panel of a component (BlockPanel.js), by the kind of its field: media, link, icon, posts,
 * address, form, yes/no, choice, a number in steps, else an input. ctx: see BlockPanel.js.
 */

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
    const label = ownText('blockFields', block.type, name, `fields.${name}`);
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
        return linkControl(ctx, id, name, field, value, set);
    }
    if (field.kind === FIELD_KIND.ICON) {
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="${id}-label">${label}</span>
                ${iconField({ labelId: `${id}-label`, set: ctx.icons, value, onChange: set })}
            </div>`;
    }
    if (field.kind === FIELD_KIND.POSTS) {
        return postsControl(ctx, id, name, value ?? [], set);
    }
    if (field.kind === FIELD_KIND.ADDRESS) {
        return addressControl(ctx, id, value, set);
    }
    if (field.kind === FIELD_KIND.FORM) {
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${label}</label>
                <select class="pf-input pf-input--select" id="${id}" @change="${(event) => set(event.target.value || null)}">
                    <option value="" ?selected="${!value}">—</option>
                    ${(ctx.forms ?? []).map(form => html`<option value="${form.id}" ?selected="${form.id === value}">${form.name}</option>`)}
                </select>
                ${(ctx.forms ?? []).length === 0 ? html`<span class="pf-hint">${get('editor.noForms')}</span>` : ''}
            </div>`;
    }
    if (field.kind === FIELD_KIND.BOOLEAN) {
        return html`
            <div class="pf-field">
                <label class="pf-checkbox">
                    <input class="pf-checkbox__input" type="checkbox" .checked="${value === true}"
                        aria-describedby="${hasHint ? hintId : ''}"
                        @change="${(event) => set(event.target.checked ? true : null)}">
                    <span class="pf-checkbox__box" aria-hidden="true"></span>
                    <span class="pf-checkbox__label">${label}</span>
                </label>
                ${hasHint ? html`<span class="pf-hint" id="${hintId}">${hint}</span>` : ''}
            </div>`;
    }
    if (field.kind === FIELD_KIND.CHOICE) {
        const current = value ?? field.default ?? null;
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${label}</label>
                <select class="pf-input pf-input--select" id="${id}"
                    @change="${(event) => set(event.target.value === '' ? null : field.choices[Number(event.target.value)])}">
                    ${field.required || field.default != null ? '' : html`<option value="" ?selected="${current == null}">—</option>`}
                    ${field.choices.map((choice, index) => html`
                        <option value="${index}" ?selected="${choice === current}">${choiceLabel(name, choice)}</option>`)}
                </select>
            </div>`;
    }
    if (field.kind === FIELD_KIND.NUMBER && field.step) {
        return slider(id, hintId, hasHint ? hint : null, name, field, value ?? field.default ?? field.min, set);
    }
    const type = INPUT_TYPES[field.kind] ?? 'text';
    return html`
        <div class="pf-field">
            <label class="pf-field__label" for="${id}">
                ${label}${field.translatable ? html` <span class="cayu-view-tag">${view.toUpperCase()}</span>` : ''}
            </label>
            ${hasHint ? html`<span class="pf-hint" id="${hintId}">${hint}</span>` : ''}
            <input class="pf-input" id="${id}" type="${type}" autocomplete="off"
                aria-describedby="${hasHint ? hintId : ''}"
                .value="${value ?? ''}"
                @change="${(event) => set(field.kind === FIELD_KIND.NUMBER && event.target.value !== '' ? Number(event.target.value) : event.target.value)}">
        </div>`;
}
