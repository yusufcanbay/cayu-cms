import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { BLOCK_SHOW, FIELD_KIND } from '../../../shared/contracts.js';
import { control } from './BlockControls.js';
import { appliesWith, fromCalendar } from '../entity/EditorModel.js';
import { fieldLabel } from '../entity/ComponentName.js';
import { FOOTER_SOCIAL } from './FooterSocialPanel.js';

/*
 * Side panel of the selected component: everything that is not typed directly in the page — links, times,
 * choices, list entries, design options, "show in". Generated from the component schema.
 *
 * ctx: { block, schema, view, inlinePaths (Set of field paths editable in the page), easyEnabled, media (library, for
 *        names), icons (name → SVG), posts (all posts, for choosing), language (of titles), addresses (of the website, the
 *        main one first), onValue(path, value, options), onList(list, change, index), onShow(show), onChooseImage(path),
 *        eventCategories (the categories of dates, ticket #32), onNewPost(), onAddressChange(address, field, value), onAddressNew(), onAddressDelete(address) } — see EditorItems.blockContext
 */

/** The fields of an events block that only mean something when it shows the calendar (ticket #32); past dates only of the calendar. */
const CALENDAR_FIELDS = ['categories', 'count', 'archive', 'month', 'subscribe'];

/** Fields of one level that belong in the panel (not typed in the page). */
/** The values of the level of {@code prefix}: the block's data, or one entry of a list ("cards[2]." → data.cards[2]). */
function levelValues(block, prefix) {
    if (prefix === '') {
        return block.data;
    }
    // "name[index]." — ✓ "cards[2].", ✗ "cards.2."
    const entry = prefix.match(/^(\w+)\[(\d+)\]\.$/);
    return entry ? block.data?.[entry[1]]?.[Number(entry[2])] : null;
}

function panelFields(ctx, fields, prefix) {
    const siblings = levelValues(ctx.block, prefix);
    return Object.entries(fields)
        .filter(([name, field]) => field.kind !== FIELD_KIND.LIST && !field.internal)
        // depends on another field with another value: not shown
        .filter(([, field]) => appliesWith(field, siblings, fields))
        // what is typed or clicked in the page itself (texts, the stars of a rating) is not repeated here
        .filter(([name, field]) => !['text', 'multiline', 'richtext', 'choice', 'phone', 'email', 'iban'].includes(field.kind)
            || !ctx.inlinePaths.has(prefix + name))
        .filter(([, field]) => field.kind !== FIELD_KIND.RICHTEXT);
}

function list(ctx, name, field) {
    const { block } = ctx;
    const items = block.data?.[name] ?? [];
    const max = field.max ?? 50;
    const change = (kind, index) => ctx.onList(name, kind, index);
    return html`
        <fieldset class="cayu-panel__list">
            <legend class="pf-field__label">${fieldLabel(field, name, get, document.documentElement.lang)}</legend>
            ${items.map((item, index) => html`
                <div class="cayu-panel__item">
                    <div class="cayu-panel__item-header">
                        <span class="cayu-panel__item-title">${get('editor.entry', { number: index + 1 })}</span>
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === 0}"
                            aria-label="${get('editor.entryUp', { number: index + 1 })}"
                            @click="${() => change('up', index)}">↑</button>
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === items.length - 1}"
                            aria-label="${get('editor.entryDown', { number: index + 1 })}"
                            @click="${() => change('down', index)}">↓</button>
                        <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                            aria-label="${get('editor.entryRemove', { number: index + 1 })}"
                            @click="${() => change('remove', index)}">✕</button>
                    </div>
                    ${panelFields(ctx, field.fields, `${name}[${index}].`).map(([child, childField]) =>
                        control(ctx, `${name}[${index}].${child}`, child, childField))}
                </div>
            `)}
            <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${items.length >= max}"
                @click="${() => change('add')}">${get('editor.entryAdd')}</button>
        </fieldset>`;
}

/** The fields of one list entry (e.g. a row of the opening hours), for the dialog that opens from the page. */
/** Fields that only mean something with another one: the alt text with a photo, the link text with a link. */
const BELONGS_TO = { alt: 'image', decorative: 'image', linkLabel: 'link' };

/**
 * A list whose entries are added, moved and typed in the page (cards, team, questions): here only what the page does not
 * show of each entry (the alt text of a photo, "decorative") — entries without such fields are left out.
 */
/** The entries of a list edited in the page that still have something for the panel (an image's text, a link's label). */
function extraEntries(ctx, name, field) {
    const items = ctx.block.data?.[name] ?? [];
    return items
        .map((item, index) => ({ item, index, fields: panelFields(ctx, field.fields, `${name}[${index}].`)
            .filter(([child]) => !ctx.inlinePaths.has(`${name}[${index}].${child}`))
            .filter(([child]) => !BELONGS_TO[child] || item[BELONGS_TO[child]]) }))
        .filter(entry => entry.fields.length > 0);
}

function entryExtras(ctx, name, field) {
    const entries = extraEntries(ctx, name, field);
    if (entries.length === 0) {
        return '';
    }
    return html`
        <fieldset class="cayu-panel__list">
            <legend class="pf-field__label">${fieldLabel(field, name, get, document.documentElement.lang)}</legend>
            ${entries.map(({ item, index, fields }) => html`
                <div class="cayu-panel__item">
                    <div class="cayu-panel__item-header">
                        <span class="cayu-panel__item-title">${entryTitle(ctx, item, index)}</span>
                    </div>
                    ${fields.map(([child, childField]) => control(ctx, `${name}[${index}].${child}`, child, childField))}
                </div>`)}
        </fieldset>`;
}

/** "Eintrag 2 – Clara Klein": the number and, to find it in the page, its title or name. */
function entryTitle(ctx, item, index) {
    const number = get('editor.entry', { number: index + 1 });
    const first = item.title ?? item.name ?? item.question;
    const text = typeof first === 'object' && first !== null ? first[ctx.view] ?? Object.values(first)[0] : first;
    return text ? `${number} – ${text}` : number;
}

export function itemFields(ctx, name, index) {
    const field = ctx.schema.fields[name];
    return panelFields(ctx, field.fields, `${name}[${index}].`).map(([child, childField]) =>
        control(ctx, `${name}[${index}].${child}`, child, childField));
}

/** What the side panel of a block shows: its fields, lists, the extras of entries edited in the page, design options. */
function panelParts(ctx) {
    const { block, schema } = ctx;
    // lists whose entries are edited by clicking them in the page are not repeated here; dates of the calendar are not the block's
    const calendar = fromCalendar(block);
    const lists = Object.entries(schema.fields ?? {})
        .filter(([name, field]) => field.kind === FIELD_KIND.LIST && !(ctx.itemLists ?? new Set()).has(name))
        .filter(([, field]) => appliesWith(field, block.data, schema.fields))
        .filter(([name]) => !(calendar && name === 'events'));
    const entryLists = Object.entries(schema.fields ?? {})
        .filter(([name, field]) => field.kind === FIELD_KIND.LIST && (ctx.entryLists ?? new Set()).has(name));
    // posts chosen by hand: all of them appear — their number does not apply
    const options = Object.entries(schema.options ?? {})
        .filter(([name]) => !(name === 'count' && block.data?.selection === 'chosen'));
    // which categories and how many: only when the block shows the calendar
    const fields = panelFields(ctx, schema.fields ?? {}, '').filter(([name]) => calendar || !CALENDAR_FIELDS.includes(name));
    return { fields, lists, entryLists, options };
}

/**
 * Whether the side panel of a block has anything to show — everything of some blocks (opening hours) is edited in the page:
 * then there is no ⚙ that would open an empty panel.
 */
export function hasPanel(ctx) {
    if ((ctx.notices ?? []).length > 0 || ctx.easyEnabled) {
        return true;
    }
    const { fields, lists, entryLists, options } = panelParts(ctx);
    return fields.length > 0 || lists.length > 0 || options.length > 0
        || entryLists.some(([name, field]) => extraEntries(ctx, name, field).length > 0);
}

export function blockPanel(ctx) {
    const { block, schema, easyEnabled } = ctx;
    const show = block.show ?? BLOCK_SHOW.ALL;
    const { fields, lists, entryLists, options } = panelParts(ctx);
    return html`
        ${(ctx.notices ?? []).map(text => html`<div class="pf-banner pf-banner--warning">${text}</div>`)}
        <div class="cayu-panel__section">
            ${block.type === FOOTER_SOCIAL ? html`<cayu-footer-social></cayu-footer-social>` : ''}
            ${fields.map(([name, field]) => control(ctx, name, name, field))}
            ${lists.map(([name, field]) => list(ctx, name, field))}
            ${entryLists.map(([name, field]) => entryExtras(ctx, name, field))}
        </div>
        ${options.length ? html`
            <div class="cayu-panel__section">
                <h3 class="cayu-panel__subtitle">${get('editor.design')}</h3>
                ${options.map(([name, field]) => control({ ...ctx, schema: { fields: schema.options }, block: optionsBlock(ctx), options: true }, name, name, field))}
            </div>` : ''}
        ${easyEnabled ? html`
            <div class="cayu-panel__section">
                <cayu-select control-id="cayu-show-${block.id}" .label="${get('editor.show')}" .value="${show}"
                    .options="${Object.values(BLOCK_SHOW).map(value => ({ value, label: get(`editor.showIn.${value}`) }))}"
                    @field-change="${(event) => ctx.onShow(event.detail.value)}"></cayu-select>
            </div>` : ''}
    `;
}

/** Options are read with the same controls — as a pseudo block whose data is the options object (changed via ctx.onValue). */
function optionsBlock(ctx) {
    const { block } = ctx;
    // its own labels and hints (blockFields.hero …) belong to the block's type
    return { id: block.id, type: block.type, data: block.options ?? {} };
}
