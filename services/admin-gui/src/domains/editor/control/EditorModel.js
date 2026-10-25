/*
 * Pure functions on the page draft (no DOM): reading/writing block fields by path, adding/moving blocks.
 * Field paths: "heading", "items[1].title". Translatable values live per view: {"de": "...", "en": "..."}.
 */

const EASY_SUFFIX = '-x-easy';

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
    for (let i = 0; i < parts.length - 1; i++) {
        const part = parts[i];
        if (node[part] == null) {
            if (!create) {
                return null;
            }
            node[part] = typeof parts[i + 1] === 'number' ? [] : {};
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
    return fallback && view.endsWith(EASY_SUFFIX) ? value?.[view.slice(0, -EASY_SUFFIX.length)] ?? null : null;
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
    let n = blocks.length + 1;
    while (used.has(`b${n}`)) {
        n++;
    }
    return `b${n}`;
}

/** New block of a component; a required list starts with one empty item so it can be filled in. */
export function newBlock(schema, blocks) {
    const data = {};
    for (const [name, field] of Object.entries(schema.fields ?? {})) {
        if (field.kind === 'list' && field.required) {
            data[name] = [{}];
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
 * Notes on a block that do not stop publishing: a map made for another address than the one now typed (map and
 * route link still show the old place), a video without subtitles, an image without description (alt text) in this
 * view. Keys under editor.notice. {@code media}: the media library (alt texts of the media).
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
    if (block.type === 'video' && data.video && schema && !readValue(block, schema, 'captions', view, { fallback: true })) {
        notices.push('videoWithoutCaptions');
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
        if (field.kind === 'list') {
            return (data[name] ?? []).some(item => imageWithoutAlt(field.fields ?? {}, item ?? {}, view, media));
        }
        if (field.kind !== 'media' || (field.accept ?? 'image') !== 'image' || !fields.alt || !data[name]) {
            return false;
        }
        const medium = media.find(m => m.id === data[name]);
        return Boolean(medium) && data.decorative !== true && !textIn(data.alt, view) && !textIn(medium.altTexts, view);
    });
}

/** Text of a view; the easy variant falls back to its language (like the website). */
function textIn(texts, view) {
    const own = texts?.[view]?.trim();
    if (own) {
        return own;
    }
    return view.endsWith(EASY_SUFFIX) ? texts?.[view.slice(0, -EASY_SUFFIX.length)]?.trim() || '' : '';
}

/** Fields shown in the side panel: everything that is not typed directly in the page. */
export const INLINE_KINDS = new Set(['text', 'multiline', 'richtext']);
