import { baseLanguage, isEasy, pageViews, siteViews } from '../../../shared/utils/views.js';
import { CROP_FIELD, FIELD_KIND, PAGE_STATUS, PAGE_TYPE } from '../../../shared/contracts.js';
import { fieldSchema } from './EditorModel.js';
import { hasConsent } from '../../forms/entity/FormModel.js';

/*
 * The page being edited as plain data — pure functions the editor's slice (EditorSlice.js) changes it with, and what
 * the editor reads from it. No DOM.
 */

/** The block of a page — or of the footer of every page (FooterEdit.js) — by its id (undefined when it is gone). */
export const blockOf = (page, blockId, footer = null) => page.content.blocks.find(block => block.id === blockId)
    ?? footer?.content.blocks.find(block => block.id === blockId);

/** The forms shown on the page that do not ask for the consent to data protection — publishing warns, it does not refuse. */
export function formsWithoutConsent(page, forms) {
    const shown = new Set(page.content.blocks.map(block => block.data?.form).filter(Boolean));
    return forms.filter(form => shown.has(form.id) && form.definition && !hasConsent(form.definition));
}

/**
 * The options of a block, edited with the same controls as its fields — as a pseudo block whose data is the options
 * object (created when first written).
 */
export function optionsBlock(block) {
    return {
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
}

/** An entry of a list by its path: "faq[2]" → { list: 'faq', index: 2 }. ✓ faq[2], team[10]  ✗ faq, faq[x] */
export function entryPath(path) {
    const match = path.match(/^(\w+)\[(\d+)\]$/);
    // the name of the list, then the position of the entry in it
    const list = 1;
    const position = 2;
    return { list: match[list], index: Number(match[position]) };
}

/** Whether an entry has nothing typed or chosen (also no text in any language). */
export function entryIsEmpty(entry) {
    return Object.values(entry ?? {}).every(value => value == null || value === ''
        || (typeof value === 'object' && Object.values(value).every(text => !text)));
}

/** A change of a list of a block in the side panel or the page: an entry up, down, removed, or one added at the end. */
export function changeList(block, list, change, index) {
    block.data = block.data ?? {};
    block.data[list] = block.data[list] ?? [];
    const entries = block.data[list];
    switch (change) {
        case 'up':
            entries.splice(index - 1, 0, entries.splice(index, 1)[0]);
            break;
        case 'down':
            entries.splice(index + 1, 0, entries.splice(index, 1)[0]);
            break;
        case 'remove':
            entries.splice(index, 1);
            break;
        case 'add':
            entries.push({});
            break;
    }
}

/** The parts of a media field that hold a section of the image: chosen in the old image, they do not fit a new one. */
export const cropPaths = (schema, path) => Object.values(CROP_FIELD).map(part => path + part).filter(cropPath => fieldSchema(schema, cropPath));

/** The required media field of a list's entries (a gallery's picture): chosen first when an entry is added; null when none. */
export function requiredPicture(schema, list) {
    const fields = schema.fields[list].fields ?? {};
    const found = Object.entries(fields).find(([, field]) => field.kind === FIELD_KIND.MEDIA && field.required);
    return found ? { name: found[0], accept: found[1].accept ?? 'image' } : null;
}

/** A new language view of a page: the title of the default language; an easy one without an own address. */
export function newTranslation(page, defaultLanguage, view) {
    const source = page.translations[defaultLanguage] ?? Object.values(page.translations)[0];
    if (isEasy(view)) {
        return { slug: null, title: source.title, description: null };
    }
    return { slug: page.translations[baseLanguage(view)]?.slug ?? source.slug, title: source.title, description: null };
}

/**
 * The views of the website the page does not have yet — to add them; an easy one only once its language is there
 * (its texts start from it).
 */
export const missingViews = (page, site) => siteViews(site).filter(view => !page.translations[view]
    && (!isEasy(view) || page.translations[baseLanguage(view)]));

/** The view the editor opens: the one asked for (from a hint), else the default language, else the first. */
export function openingView(page, site, asked) {
    const shown = pageViews(page, site);
    if (shown.includes(asked)) {
        return asked;
    }
    return shown.includes(site.defaultLanguage) ? site.defaultLanguage : shown[0];
}

/** The view of an earlier version shown: the current one if it has it, else the default language, else its first. */
export function revisionView(revision, view, defaultLanguage) {
    const views = Object.keys(revision.titles);
    if (views.includes(view)) {
        return view;
    }
    return views.includes(defaultLanguage) ? defaultLanguage : views[0];
}

/** The posts among all pages, newest first (by post date, else last change) — to choose from in latest posts. */
export function postsOf(pages) {
    const date = (post) => post.postDate ?? post.dateModified ?? '';
    return pages.filter(page => page.type === PAGE_TYPE.POST).sort((first, second) => date(second).localeCompare(date(first)));
}

/** Pages that are not online (this one as it is now included) — their menu entries are marked in the preview. */
export function draftPages(pages, page) {
    const drafts = new Set(pages.filter(other => other.status === PAGE_STATUS.DRAFT).map(other => other.id));
    if (page.status === PAGE_STATUS.DRAFT) {
        drafts.add(page.id);
    } else {
        drafts.delete(page.id);
    }
    return drafts;
}

/** The state "Publish" shows: a draft, online with changes not online yet, or online as it is. */
export function publishState(page) {
    if (page.status === PAGE_STATUS.DRAFT) {
        return 'draft';
    }
    return page.unpublishedChanges ? 'changed' : 'online';
}

/** Why the editor itself refuses something (no address for a map …), in the shape of an error of the server (errorInfo). */
export const refusal = (key, values = {}) => ({ code: null, details: values, cancelled: false, fallbackKey: key });

/** Whether the page is the one open now — an answer of the server may come once another one is. */
export const isOpen = (state, pageId) => state.page?.id === pageId;

/** Which save failed (error.fromSave): page and footer are saved side by side, only the save of the same one takes its error away. */
export const SAVE_OF = { PAGE: 'page', FOOTER: 'footer' };

/** After a save that worked: its own error goes, the status is that of page and footer together. */
export function saveSucceeded(state, saveOf) {
    if (state.error?.fromSave === saveOf) {
        state.error = null;
    }
    if (state.error?.fromSave) {
        state.status = 'error';
    } else {
        state.status = state.dirty || state.footerDirty ? 'unsaved' : 'saved';
    }
    state.savedAt += 1;
}

/** What the server says after saving or publishing that the draft takes over — the texts typed meanwhile stay. */
export const SERVER_FIELDS = ['version', 'postDate', 'views', 'status', 'unpublishedChanges'];
