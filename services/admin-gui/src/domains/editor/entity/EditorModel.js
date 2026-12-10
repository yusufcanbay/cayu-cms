import { baseLanguage, isEasy } from '../../../shared/utils/views.js';
import { FIELD_KIND, MEDIA_KIND } from '../../../shared/contracts.js';

/*
 * Pure functions on the page draft (no DOM): reading/writing block fields by path, adding/moving blocks.
 * Field paths: "heading", "items[1].title". Translatable values live per view: {"de": "...", "en": "..."}.
 */

/** "items[1].title" → ["items", 1, "title"] */
export function parsePath(path) {
    const parts = [];
    for (const segment of path.split('.')) {
        const match = segment.match(/^([A-Za-z0-9]+)\[(\d+)]$/);
        if (match) {
            parts.push(match[1], Number(match[2]));
        } else {
            parts.push(segment);
        }
    }
    return parts;
}

/** Schema of the field at a path (lists descend into their item fields). */
export function fieldSchema(schema, path) {
    let fields = schema?.fields ?? {};
    let field = null;
    for (const part of parsePath(path)) {
        if (typeof part === 'number') {
            continue;
        }
        field = fields[part];
        if (!field) {
            return null;
        }
        fields = field.fields ?? {};
    }
    return field;
}

function container(data, parts, create) {
    let node = data;
    for (let index = 0; index < parts.length - 1; index++) {
        const part = parts[index];
        if (node[part] == null) {
            if (!create) {
                return null;
            }
            node[part] = typeof parts[index + 1] === 'number' ? [] : {};
        }
        node = node[part];
    }
    return node;
}

/** Value of a field in a view; the easy-language view falls back to its language only when asked to. */
export function readValue(block, schema, path, view, { fallback = false } = {}) {
    const parts = parsePath(path);
    const parent = container(block.data ?? {}, parts, false);
    const value = parent?.[parts[parts.length - 1]];
    const field = fieldSchema(schema, path);
    if (!field?.translatable) {
        return value ?? null;
    }
    const own = value?.[view];
    if (own != null && own !== '') {
        return own;
    }
    return fallback && isEasy(view) ? value?.[baseLanguage(view)] ?? null : null;
}

/** Sets a field; empty values are removed (the backend does the same). */
export function writeValue(block, schema, path, view, value) {
    block.data = block.data ?? {};
    const parts = parsePath(path);
    const key = parts[parts.length - 1];
    const parent = container(block.data, parts, true);
    const empty = value == null || (typeof value === 'string' && value.trim() === '');
    const field = fieldSchema(schema, path);
    if (!field?.translatable) {
        if (empty) {
            delete parent[key];
        } else {
            parent[key] = value;
        }
        return;
    }
    const texts = typeof parent[key] === 'object' && parent[key] !== null ? parent[key] : {};
    if (empty) {
        delete texts[view];
    } else {
        texts[view] = value;
    }
    if (Object.keys(texts).length === 0) {
        delete parent[key];
    } else {
        parent[key] = texts;
    }
}

/** "b1", "b2" … — first id not used yet. */
export function uniqueId(blocks) {
    const used = new Set(blocks.map(block => block.id));
    let next = blocks.length + 1;
    while (used.has(`b${next}`)) {
        next++;
    }
    return `b${next}`;
}

/**
 * New block of a component; a required list starts with one empty item so it can be filled in; a field with an initial value gets it (blocks made
 * before keep their empty field — an events block of old keeps its own list, a new one shows the calendar).
 */
export function newBlock(schema, blocks) {
    const data = {};
    for (const [name, field] of Object.entries(schema.fields ?? {})) {
        if (field.kind === FIELD_KIND.LIST && field.required) {
            data[name] = [{}];
        }
        if (field.initial !== undefined) {
            data[name] = field.initial;
        }
    }
    return { type: schema.type, id: uniqueId(blocks), data };
}

/** Moves a block by delta (-1 up, +1 down); returns false at the edges. */
export function moveBlock(blocks, index, delta) {
    const target = index + delta;
    if (target < 0 || target >= blocks.length) {
        return false;
    }
    const [block] = blocks.splice(index, 1);
    blocks.splice(target, 0, block);
    return true;
}

/**
 * Moves a block to an insertion point given in the original order (0 = before the first block, length = after the
 * last), as a drop between two blocks yields it; returns false if the block would stay where it is.
 */
export function moveBlockTo(blocks, index, insertAt) {
    const target = insertAt > index ? insertAt - 1 : insertAt;
    if (target === index || target < 0 || target >= blocks.length) {
        return false;
    }
    const [block] = blocks.splice(index, 1);
    blocks.splice(target, 0, block);
    return true;
}

/**
 * Notes on a block worked out here: a map made for another address than the one now typed (map and route link still
 * show the old place), an image without description (alt text) in this view — that one keeps the view offline. The
 * other accessibility hints come from the server (AccessibilityControl). Keys under editor.notice. {@code media}: the
 * media library (alt texts of the media).
 */
export function blockNotices(block, schema, view, media = []) {
    const data = block.data ?? {};
    const notices = [];
    if (schema && imageWithoutAlt(schema.fields ?? {}, data, view, media)) {
        notices.push('imageWithoutAlt');
    }
    if (block.type === 'map' && data.map && data.mapAddress != null && data.mapAddress !== (data.address ?? '').trim()) {
        notices.push('mapOutdated');
    }
    return notices;
}

/**
 * True if an image of these fields (also in lists) has no alt text in this view — neither the block's own "alt"
 * nor the medium's, as the website picks it — and is not marked as decorative. Only images whose component has an
 * "alt" field (not map, not poster); an unknown medium is left out (the website does not show it). Same rule as the
 * server, which then holds this view back from publishing.
 */
function imageWithoutAlt(fields, data, view, media) {
    return Object.entries(fields).some(([name, field]) => {
        if (field.kind === FIELD_KIND.LIST) {
            return (data[name] ?? []).some(item => imageWithoutAlt(field.fields ?? {}, item ?? {}, view, media));
        }
        if (field.kind !== FIELD_KIND.MEDIA || (field.accept ?? MEDIA_KIND.IMAGE) !== MEDIA_KIND.IMAGE || !fields.alt || !data[name]) {
            return false;
        }
        const medium = media.find(candidate => candidate.id === data[name]);
        return Boolean(medium) && data.decorative !== true && !textIn(data.alt, view) && !textIn(medium.altTexts, view);
    });
}

/** Text of a view; the easy variant falls back to its language (like the website). */
function textIn(texts, view) {
    const own = texts?.[view]?.trim();
    if (own) {
        return own;
    }
    return isEasy(view) ? texts?.[baseLanguage(view)]?.trim() || '' : '';
}

/** An events block showing the calendar (ticket #32) — one made before there was a calendar has no source and keeps its own list. */
export const fromCalendar = (block) => block.type === 'events' && block.data?.source === 'calendar';

/**
 * Whether a field counts beside the values of its level (siblings): always, or while the field it depends on has the value named — e.g. the
 * category of products only when they come from a category ({"when": {"field": "mode", "is": "category"}}). levelFields: the schemas of that
 * level, for the default of the field depended on.
 */
export function appliesWith(field, siblings, levelFields) {
    if (!field.when) {
        return true;
    }
    // nothing chosen yet: the other field shows its default, so that counts (a new block stores none)
    const value = siblings?.[field.when.field] ?? levelFields?.[field.when.field]?.default;
    return value === field.when.is;
}

/**
 * The choices of a choice field for a select: by their place (a choice may be a number or a text), the label of a choice that brings one in
 * the view (else its first), else the text the admin has for it (plainLabel).
 */
export function choiceOptions(field, view, plainLabel) {
    return field.choices.map((choice, index) => {
        if (choice !== null && typeof choice === 'object') {
            return { value: String(index), label: choice.label[view] ?? choice.label[view.split('-')[0]] ?? Object.values(choice.label)[0] };
        }
        return { value: String(index), label: plainLabel(choice) };
    });
}

/** The stored value of a choice (a labelled one keeps only its value). */
export const choiceValue = (choice) => (choice !== null && typeof choice === 'object' ? choice.value : choice);

