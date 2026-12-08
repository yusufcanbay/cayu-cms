import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { readValue } from '../entity/EditorModel.js';
import { icon } from '../../../shared/icons.js';
import { parseLink } from '../../../shared/utils/linkTarget.js';
import { pageTitle } from '../../../shared/utils/views.js';
import { ADDRESS_FIELDS, PAGE_STATUS } from '../../../shared/contracts.js';

/*
 * The controls of the side panel that choose something (BlockControls.js): the address of a contact box, the target of
 * a link, a number in steps, the posts of the latest posts. ctx: see BlockPanel.js.
 */

/** The inputs of an address: a phone number and a mail address get the keyboard for them. */
const ADDRESS_INPUT_TYPES = { name: 'text', street: 'text', postalCode: 'text', city: 'text', phone: 'tel', email: 'email' };

/**
 * The address a contact box shows: one of the website's addresses (the main one unless another is chosen), or a new one —
 * and below it all its fields. They are the address itself: typed here, changed on every page that shows it.
 */
export function addressControl(ctx, id, value, set) {
    const addresses = ctx.addresses ?? [];
    const shown = addresses.find(address => address.id === value) ?? addresses.find(address => address.main) ?? null;
    const labelOf = (address, index) => {
        const name = address.name || get('editor.address.unnamed', { number: index + 1 });
        return address.main ? get('editor.address.mainName', { name }) : name;
    };
    // the main address is named by none: a page made later shows it too
    const choose = (event) => {
        const chosen = addresses.find(address => address.id === event.detail.value);
        set(chosen.main ? null : chosen.id);
    };
    const whereId = `${id}-where`;
    return html`
        <fieldset class="cayu-panel__list">
            <legend class="pf-field__label">${get('editor.address.legend')}</legend>
            ${addresses.length ? html`
                <cayu-select control-id="${id}" .label="${get('editor.address.choose')}" .value="${shown?.id ?? ''}"
                    .options="${addresses.map((address, index) => ({ value: address.id, label: labelOf(address, index) }))}"
                    @field-change="${choose}"></cayu-select>` : html`<p class="pf-hint">${get('editor.address.none')}</p>`}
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
    return html`
        <cayu-input control-id="${id}-${field}" type="${ADDRESS_INPUT_TYPES[field]}" autocomplete="off" describedby="${whereId}"
            .label="${get(`editor.address.fields.${field}`)}" .value="${address[field] ?? ''}"
            @field-commit="${(event) => ctx.onAddressChange(address, field, event.detail.value)}"></cayu-input>`;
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
export function linkControl(ctx, id, name, field, value, set) {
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
export function slider(id, hintId, hint, name, field, current, set) {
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
export function postsControl(ctx, id, name, chosen, set) {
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

/**
 * The categories of dates an events block shows (ticket #32): ticked ones, none ticked = all. The names in any language (they are typed in the first
 * one under "Termine"). Without categories a hint where they are made.
 */
export function categoriesControl(ctx, id, label, hint, chosen, set) {
    const categories = ctx.eventCategories ?? [];
    const toggle = (categoryId) => set(chosen.includes(categoryId) ? chosen.filter(other => other !== categoryId) : [...chosen, categoryId]);
    if (!categories.length) {
        return html`
            <div class="pf-field">
                <span class="pf-field__label">${label}</span>
                <span class="pf-hint">${get('editor.calendar.noCategories')}</span>
            </div>`;
    }
    return html`
        <fieldset class="cayu-panel__list" aria-describedby="${hint ? `${id}-hint` : ''}">
            <legend class="pf-field__label">${label}</legend>
            ${hint ? html`<span class="pf-hint" id="${id}-hint">${hint}</span>` : ''}
            ${categories.map(category => html`
                <label class="pf-checkbox">
                    <input type="checkbox" .checked="${chosen.includes(category.id)}" @change="${() => toggle(category.id)}">
                    ${Object.values(category.names)[0] ?? ''}
                </label>`)}
        </fieldset>`;
}
