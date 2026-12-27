import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get } from '../../../shared/services/Action.js';
import { savePage } from '../../pages/control/PageControl.js';
import { loadDesign, saveDesign, saveSite } from '../../settings/control/SettingsControl.js';
import { homePageLoaded, siteLoaded } from '../../settings/entity/SiteSlice.js';
import { pagesLoaded } from '../../pages/entity/PagesSlice.js';
import { loadEvents } from '../../events/control/EventsRequests.js';
import { loadPageReview } from '../../review/control/ReviewRequests.js';
import { createMap, loadMedia } from '../../media/control/MediaControl.js';
import { loadPageHints } from '../../accessibility/control/AccessibilityControl.js';
import { createAddress, deleteAddress, loadAddresses, saveAddress } from './AddressControl.js';
import { openingView } from '../entity/EditorDraft.js';
import { extensionSchemas } from '../entity/ComponentName.js';
import { ADDRESS_FIELDS } from '../../../shared/contracts.js';
import { footerOf } from '../entity/FooterEdit.js';
import { footerSaves } from './FooterRequests.js';

// own file next to the other controls: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** A request that only says why it failed. */
const request = (type, run) => createAsyncThunk(type, async (arg, api) => {
    try {
        return await run(arg, api);
    } catch (err) {
        return api.rejectWithValue(errorInfo(err));
    }
});

/**
 * The page with everything the editor offers: the components, forms, media, icons, addresses and the footer — all in one
 * request (ticket #47: on a server further away each request costs its way there and back). The website, its pages and
 * start page, the dates and the review state of the page go into their slices on the way. askedView: from a hint of the
 * overview (?view=de).
 */
export const openEditor = createAsyncThunk('editor/open', async ({ pageId, askedView }, { dispatch, getState, requestId, rejectWithValue }) => {
    try {
        // what is still being saved comes first: the page opened again (or the footer, the same on every page) must not be the one before
        await Promise.all([saving, footerSaves()]);
        const data = (await get(`/api/admin/editor/${pageId}`)).data;
        // the store freezes what it holds: each slice gets its own copy
        dispatch(siteLoaded(structuredClone(data.site)));
        dispatch(homePageLoaded(data.homePage?.pageId ?? null));
        dispatch(pagesLoaded(structuredClone(data.pages)));
        // asked for with the page: an answer the list of dates still waits for is older
        dispatch(loadEvents.pending(requestId));
        dispatch(loadEvents.fulfilled({ events: data.events, categories: data.eventCategories, scope: data.eventScope }, requestId));
        // another page opened meanwhile: the review state belongs to that one
        if (getState().editor.pageId === pageId) {
            dispatch(loadPageReview.pending(requestId, pageId));
            dispatch(loadPageReview.fulfilled(data.review, requestId, pageId));
        }
        // the footer components only come for an admin: only an admin edits the footer (ticket #45)
        const schemas = Object.fromEntries([...data.components, ...extensionSchemas(data.extensionBlocks), ...data.footerComponents]
            .map(schema => [schema.type, schema]));
        return { page: data.page, schemas, forms: data.forms, media: data.media, icons: data.icons, addresses: data.addresses, ai: data.ai,
            view: openingView(data.page, data.site, askedView), footer: data.footer ? footerOf(data.footer) : null };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/**
 * The draft as it is now, saved — the server answers its new version and state. Only when it was changed; left: the page as it was when it was
 * left (another one is open now), with changes for sure.
 */
export const draftSaved = createAsyncThunk('editor/save', async ({ page }, { rejectWithValue }) => {
    try {
        return await savePage(page.id, { translations: page.translations, content: page.content, postDate: page.postDate ?? null, version: page.version });
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
}, { condition: ({ left }, { getState }) => left || getState().editor.dirty });

/**
 * One save after the other: each starts once the one before is in the store — so the version it sends is the newest
 * (the server refuses an older one). Resolves when this save is done or failed.
 */
let saving = Promise.resolve();
/** The answer of the last save: its version is the newest also for a page no longer in the store. */
let lastSaved = null;

export const saveDraft = () => (dispatch, getState) => {
    const { page: asked, dirty } = getState().editor;
    saving = saving.then(async () => {
        const { page } = getState().editor;
        const left = dirty && page?.id !== asked.id;
        const result = await dispatch(draftSaved({ page: left ? withNewestVersion(asked) : page, left }));
        if (!result.error) {
            lastSaved = result.payload;
        }
        return result;
    });
    return saving;
};

function withNewestVersion(page) {
    if (lastSaved?.id !== page.id) {
        return page;
    }
    return { ...page, version: Math.max(page.version, lastSaved.version) };
}

/** The media again (newly uploaded ones: their names in the side panel). */
export const loadEditorMedia = request('editor/media', () => loadMedia());

/** The addresses again: which pages show them changes with every save. */
export const refreshAddresses = request('editor/addresses', () => loadAddresses());

/** The accessibility hints of a view; without them the editor works as before. */
export const loadHints = createAsyncThunk('editor/hints', async ({ pageId, view }) => ({ pageId, view, hints: await loadPageHints(pageId, view) }));

/** The name of the website typed in the header (it applies to every page). */
export const saveSiteName = request('editor/siteName', (name, { getState }) => saveSite({ ...getState().site.site, name }));

/** Another logo for the whole website. */
export const chooseLogo = request('editor/logo', async (mediaId) => {
    const design = await loadDesign();
    return saveDesign({ ...design, logoId: mediaId });
});

/** A field of an address typed in the side panel: saved for the whole website, with the other fields as they are in the store. */
export const changeAddress = request('editor/address', ({ addressId, field, value }, { getState }) => {
    const address = getState().editor.addresses.find(({ id }) => id === addressId);
    const values = Object.fromEntries(ADDRESS_FIELDS.map(name => [name, address[name] ?? '']));
    values[field] = value.trim();
    return saveAddress(addressId, values);
});

/** One field after the other: each save sends the whole address, so it needs the one before in the store. */
let savingAddress = Promise.resolve();

export const saveAddressField = (change) => (dispatch) => {
    savingAddress = savingAddress.then(() => dispatch(changeAddress(change)));
    return savingAddress;
};

/** A new, empty address. */
export const createAddressFor = request('editor/addressNew', () => createAddress({ name: '' }));

export const removeAddress = request('editor/addressRemove', (id) => deleteAddress(id));

/** A map picture of an address — the only moment anything is loaded from OpenStreetMap. */
export const makeMap = request('editor/map', ({ address, view }) => createMap(address, view));
