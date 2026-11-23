import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { readValue, writeValue } from '../control/EditorModel.js';
import { iconField } from '../../../shared/components/IconDialog.js';
import { icon } from '../../../shared/icons.js';
import { parseLink } from '../../../shared/utils/linkTarget.js';
import { pageTitle } from '../../../shared/utils/views.js';
import { ADDRESS_FIELDS, BLOCK_SHOW, FIELD_KIND, MEDIA_KIND, PAGE_STATUS } from '../../../shared/contracts.js';

/*
 * Side panel of the selected component: everything that is not typed directly in the page — links, times,
 * choices, list entries, design options, "show in". Generated from the component schema.
 *
 * ctx: { block, schema, view, inlinePaths (Set of field paths editable in the page), easyEnabled, media (library, for
 *        names), icons (name → SVG), posts (all posts, for choosing), language (of titles), addresses (of the website, the
 *        main one first), onChange(), onChooseImage(path), onNewPost(), onAddressChange(address, field, value),
 *        onAddressNew(), onAddressDelete(address) }
 */

const INPUT_TYPES = { email: 'email', phone: 'tel', time: 'time', date: 'date', number: 'number', text: 'text', multiline: 'text' };
/** The inputs of an address: a phone number and a mail address get the keyboard for them. */
const ADDRESS_INPUT_TYPES = { name: 'text', street: 'text', postalCode: 'text', city: 'text', phone: 'tel', email: 'email' };

function fieldId(blockId, path) {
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

function control(ctx, path, name, field) {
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
    const set = (newValue) => {
        writeValue(block, schema, path, view, newValue);
        ctx.onChange();
    };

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

/**
 * The address a contact box shows: one of the website's addresses (the main one unless another is chosen), or a new one —
 * and below it all its fields. They are the address itself: typed here, changed on every page that shows it.
 */
function addressControl(ctx, id, value, set) {
    const addresses = ctx.addresses ?? [];
    const shown = addresses.find(address => address.id === value) ?? addresses.find(address => address.main) ?? null;
    const labelOf = (address, index) => {
        const name = address.name || get('editor.address.unnamed', { number: index + 1 });
        return address.main ? get('editor.address.mainName', { name }) : name;
    };
    // the main address is named by none: a page made later shows it too
    const choose = (event) => {
        const chosen = addresses.find(address => address.id === event.target.value);
        set(chosen.main ? null : chosen.id);
    };
    const whereId = `${id}-where`;
    return html`
        <fieldset class="cayu-panel__list">
            <legend class="pf-field__label">${get('editor.address.legend')}</legend>
            ${addresses.length ? html`
                <label class="pf-field__label" for="${id}">${get('editor.address.choose')}</label>
                <select class="pf-input pf-input--select" id="${id}" @change="${choose}">
                    ${addresses.map((address, index) => html`
                        <option value="${address.id}" ?selected="${address.id === shown?.id}">${labelOf(address, index)}</option>`)}
                </select>` : html`<p class="pf-hint">${get('editor.address.none')}</p>`}
            <div class="cayu-panel__actions">
                <button type="button" class="pf-btn pf-btn--tonal" @click="${() => ctx.onAddressNew()}">${icon('plus')} ${get('editor.address.new')}</button>
            </div>
            ${shown ? html`
                <p class="pf-hint" id="${whereId}">${whereShown(ctx, shown)}</p>
                ${ADDRESS_FIELDS.map(field => addressInput(ctx, id, shown, field, whereId))}
                ${shown.main ? '' : html`
                    <div class="cayu-panel__actions">
                        <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => ctx.onAddressDelete(shown)}">
                            ${get('editor.address.delete')}</button>
                    </div>`}` : ''}
        </fieldset>`;
}

/** One field of an address — saved when it is left, for every page that shows the address. */
function addressInput(ctx, id, address, field, whereId) {
    const inputId = `${id}-${field}`;
    return html`
        <div class="pf-field">
            <label class="pf-field__label" for="${inputId}">${get(`editor.address.fields.${field}`)}</label>
            <input class="pf-input" id="${inputId}" type="${ADDRESS_INPUT_TYPES[field]}" autocomplete="off" aria-describedby="${whereId}"
                .value="${address[field] ?? ''}"
                @change="${(event) => ctx.onAddressChange(address, field, event.target.value)}">
        </div>`;
}

/** "Changes everywhere it is shown: Start, Contact" — the pages whose contact boxes show it (this one too). */
function whereShown(ctx, address) {
    const titles = (address.pages ?? [])
        .map(pageId => (ctx.pages ?? []).find(page => page.id === pageId))
        .filter(Boolean)
        .map(page => pageTitle(page, ctx.language));
    const where = titles.length ? get('editor.address.shownOn', { pages: titles.join(', ') }) : get('editor.address.shownNowhere');
    return address.main ? `${where} ${get('editor.address.mainHint')}` : where;
}

/** Where a link leads, in words ("Seite: Kontakt", "Anrufen: +49…"), and a button to the dialog that chooses it. */
function linkControl(ctx, id, name, field, value, set) {
    const choose = async () => {
        const chosen = await ctx.onChooseLink(value, !field.required);
        if (chosen !== null) {
            set(chosen || null);
        }
    };
    return html`
        <div class="pf-field">
            <span class="pf-field__label" id="${id}-label">${get(`fields.${name}`)}</span>
            <span class="cayu-panel__file" id="${id}-target">${linkSummary(ctx, value)}</span>
            <div class="cayu-panel__actions">
                <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="${id}-label ${id}-target" @click="${choose}">
                    ${get(value ? 'linkTarget.change' : 'linkTarget.choose')}</button>
            </div>
        </div>`;
}

function linkSummary(ctx, value) {
    if (!value) {
        return get('linkTarget.summary.none');
    }
    const target = parseLink(value, ctx.pages ?? [], ctx.pathOf);
    if (target.kind === 'page') {
        const page = (ctx.pages ?? []).find(candidate => candidate.id === target.pageId);
        return page ? get('linkTarget.summary.page', { title: pageTitle(page, ctx.language) }) : get('linkTarget.pageGone');
    }
    if (target.site) {
        return get(`linkTarget.summary.own.${target.kind}`);
    }
    return get(`linkTarget.summary.${target.kind}`, { text: target.text });
}

/** A number in steps (e.g. the image width): a slider, the value beside it; saved when let go. */
function slider(id, hintId, hint, name, field, current, set) {
    const unitKey = `fieldUnits.${name}`;
    const withUnit = (value) => {
        const text = get(unitKey, { value });
        return text === `[${unitKey}]` ? String(value) : text;
    };
    const show = (event) => {
        const shown = withUnit(event.target.value);
        // the output's value (not its text): lit renders that property, so both stay in step
        event.target.nextElementSibling.value = shown;
        event.target.setAttribute('aria-valuetext', shown);
    };
    return html`
        <div class="pf-field">
            <label class="pf-field__label" for="${id}">${get(`fields.${name}`)}</label>
            ${hint ? html`<span class="pf-hint" id="${hintId}">${hint}</span>` : ''}
            <div class="pf-slider">
                <input class="pf-slider__input" id="${id}" type="range" min="${field.min}" max="${field.max}" step="${field.step}"
                    .value="${String(current)}" aria-valuetext="${withUnit(current)}" aria-describedby="${hint ? hintId : ''}"
                    @input="${show}" @change="${(event) => set(Number(event.target.value))}">
                <output class="pf-slider__value" for="${id}" .value="${withUnit(current)}"></output>
            </div>
        </div>`;
}

/**
 * Posts of the latest-posts component: automatically the newest (a note how many), or chosen by hand — in their order,
 * added from the list of all posts, moved and removed. A new post can be written right from here.
 */
function postsControl(ctx, id, name, chosen, set) {
    const { block, schema, view } = ctx;
    const selection = readValue(block, schema, 'selection', view) ?? 'latest';
    const posts = ctx.posts ?? [];
    const title = (post) => post.translations[ctx.language]?.title ?? Object.values(post.translations)[0]?.title ?? '';
    const newPost = html`
        <button type="button" class="pf-btn pf-btn--tonal" @click="${() => ctx.onNewPost()}">${icon('plus')} ${get('editor.posts.new')}</button>`;
    if (selection !== 'chosen') {
        const count = block.options?.count ?? 3;
        return html`
            <div class="pf-field">
                <span class="pf-hint">${get('editor.posts.latestHint', { count })}</span>
                <div class="cayu-panel__actions">${newPost}</div>
            </div>`;
    }
    const move = (from, to) => {
        const next = [...chosen];
        next.splice(to, 0, next.splice(from, 1)[0]);
        set(next);
    };
    const remaining = posts.filter(post => !chosen.includes(post.id));
    const entries = chosen.map(postId => posts.find(post => post.id === postId)).filter(Boolean);
    return html`
        <fieldset class="cayu-panel__list">
            <legend class="pf-field__label">${get(`fields.${name}`)}</legend>
            ${entries.length ? html`
                <ol class="cayu-panel__chosen">
                    ${entries.map((post, index) => html`
                        <li class="cayu-panel__chosen-item">
                            <span class="cayu-panel__chosen-title">${title(post)}
                                ${post.status !== PAGE_STATUS.PUBLISHED ? html`<span class="pf-badge">${get('editor.posts.draft')}</span>` : ''}
                            </span>
                            <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === 0}"
                                aria-label="${get('editor.posts.up', { title: title(post) })}"
                                @click="${() => move(index, index - 1)}">${icon('arrow-up', 18)}</button>
                            <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === entries.length - 1}"
                                aria-label="${get('editor.posts.down', { title: title(post) })}"
                                @click="${() => move(index, index + 1)}">${icon('arrow-down', 18)}</button>
                            <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                                aria-label="${get('editor.posts.remove', { title: title(post) })}"
                                @click="${() => set(chosen.filter(other => other !== post.id))}">${icon('x', 18)}</button>
                        </li>`)}
                </ol>` : html`<p class="pf-hint">${get('editor.posts.none')}</p>`}
            ${remaining.length ? html`
                <label class="pf-field__label" for="${id}-add">${get('editor.posts.add')}</label>
                <select class="pf-input pf-input--select" id="${id}-add"
                    @change="${(event) => { if (event.target.value) { set([...chosen, event.target.value]); } }}">
                    <option value="" selected>${get('editor.posts.choose')}</option>
                    ${remaining.map(post => html`<option value="${post.id}">${title(post)}${post.status !== PAGE_STATUS.PUBLISHED
                        ? ` (${get('editor.posts.draft')})` : ''}</option>`)}
                </select>` : ''}
            <div class="cayu-panel__actions">${newPost}</div>
        </fieldset>`;
}

/** Fields of one level that belong in the panel (not typed in the page). */
function panelFields(ctx, fields, prefix) {
    return Object.entries(fields)
        .filter(([name, field]) => field.kind !== FIELD_KIND.LIST && !field.internal)
        // what is typed or clicked in the page itself (texts, the stars of a rating) is not repeated here
        .filter(([name, field]) => !['text', 'multiline', 'richtext', 'choice', 'phone', 'email'].includes(field.kind)
            || !ctx.inlinePaths.has(prefix + name))
        .filter(([, field]) => field.kind !== FIELD_KIND.RICHTEXT);
}

function list(ctx, name, field) {
    const { block } = ctx;
    const items = block.data?.[name] ?? [];
    const max = field.max ?? 50;
    const change = (mutate) => {
        block.data = block.data ?? {};
        block.data[name] = block.data[name] ?? [];
        mutate(block.data[name]);
        ctx.onChange();
    };
    return html`
        <fieldset class="cayu-panel__list">
            <legend class="pf-field__label">${get(`fields.${name}`)}</legend>
            ${items.map((item, index) => html`
                <div class="cayu-panel__item">
                    <div class="cayu-panel__item-header">
                        <span class="cayu-panel__item-title">${get('editor.entry', { number: index + 1 })}</span>
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === 0}"
                            aria-label="${get('editor.entryUp', { number: index + 1 })}"
                            @click="${() => change(list => list.splice(index - 1, 0, list.splice(index, 1)[0]))}">↑</button>
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === items.length - 1}"
                            aria-label="${get('editor.entryDown', { number: index + 1 })}"
                            @click="${() => change(list => list.splice(index + 1, 0, list.splice(index, 1)[0]))}">↓</button>
                        <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                            aria-label="${get('editor.entryRemove', { number: index + 1 })}"
                            @click="${() => change(list => list.splice(index, 1))}">✕</button>
                    </div>
                    ${panelFields(ctx, field.fields, `${name}[${index}].`).map(([child, childField]) =>
                        control(ctx, `${name}[${index}].${child}`, child, childField))}
                </div>
            `)}
            <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${items.length >= max}"
                @click="${() => change(list => list.push({}))}">${get('editor.entryAdd')}</button>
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
            <legend class="pf-field__label">${get(`fields.${name}`)}</legend>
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
    // lists whose entries are edited by clicking them in the page are not repeated here
    const lists = Object.entries(schema.fields ?? {})
        .filter(([name, field]) => field.kind === FIELD_KIND.LIST && !(ctx.itemLists ?? new Set()).has(name));
    const entryLists = Object.entries(schema.fields ?? {})
        .filter(([name, field]) => field.kind === FIELD_KIND.LIST && (ctx.entryLists ?? new Set()).has(name));
    // posts chosen by hand: all of them appear — their number does not apply
    const options = Object.entries(schema.options ?? {})
        .filter(([name]) => !(name === 'count' && block.data?.selection === 'chosen'));
    return { fields: panelFields(ctx, schema.fields ?? {}, ''), lists, entryLists, options };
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
            ${fields.map(([name, field]) => control(ctx, name, name, field))}
            ${lists.map(([name, field]) => list(ctx, name, field))}
            ${entryLists.map(([name, field]) => entryExtras(ctx, name, field))}
        </div>
        ${options.length ? html`
            <div class="cayu-panel__section">
                <h3 class="cayu-panel__subtitle">${get('editor.design')}</h3>
                ${options.map(([name, field]) => control({ ...ctx, schema: { fields: schema.options }, block: optionsBlock(ctx) }, name, name, field))}
            </div>` : ''}
        ${easyEnabled ? html`
            <div class="cayu-panel__section">
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-show-${block.id}">${get('editor.show')}</label>
                    <select class="pf-input pf-input--select" id="cayu-show-${block.id}"
                        @change="${(event) => { if (event.target.value === BLOCK_SHOW.ALL) { delete block.show; } else { block.show = event.target.value; } ctx.onChange(); }}">
                        ${Object.values(BLOCK_SHOW).map(value => html`
                            <option value="${value}" ?selected="${show === value}">${get(`editor.showIn.${value}`)}</option>`)}
                    </select>
                </div>
            </div>` : ''}
    `;
}

/** Options are edited with the same controls — as a pseudo block whose data is the options object. */
function optionsBlock(ctx) {
    const { block } = ctx;
    const pseudo = {
        id: block.id,
        // its own labels and hints (blockFields.hero …) belong to the block's type
        type: block.type,
        get data() {
            block.options = block.options ?? {};
            return block.options;
        },
        set data(value) {
            block.options = value;
        },
    };
    return pseudo;
}
