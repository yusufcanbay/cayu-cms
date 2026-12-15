import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadComponents, loadExtensionBlocks, loadForms, loadIcons, loadPage, loadPages, savePage } from '../../pages/control/PageControl.js';
import { loadDesign, loadHomePage, loadSite, saveDesign, saveSite } from '../../settings/control/SettingsControl.js';
import { createMap, loadMedia } from '../../media/control/MediaControl.js';
import { loadPageHints } from '../../accessibility/control/AccessibilityControl.js';
import { loadAiStatus } from '../../accessibility/control/AiControl.js';
import { createAddress, deleteAddress, loadAddresses, saveAddress } from './AddressControl.js';
import { openingView } from '../entity/EditorDraft.js';
import { extensionSchemas } from '../entity/ComponentName.js';
import { ADDRESS_FIELDS } from '../../../shared/contracts.js';
import { isAdmin } from '../../../shared/session.js';
import { loadFooter, loadFooterComponents } from './FooterRequests.js';
import { footerOf } from '../entity/FooterEdit.js';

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
 * The page with everything the editor offers: the components, forms, media, icons and addresses; the website, its
 * pages and start page go into their slices on the way. askedView: from a hint of the overview (?view=de).
 */
export const openEditor = createAsyncThunk('editor/open', async ({ pageId, askedView }, { rejectWithValue }) => {
    try {
        // the footer of every page: only an admin edits it (ticket #45) — asked together with the rest, not after it: one round trip less per page
        const admin = isAdmin();
        const [page, site, components, forms, media, icons, , , addresses, extensions, footer, footerComponents] = await Promise.all([loadPage(pageId),
            loadSite(), loadComponents(), loadForms(), loadMedia(), loadIcons(), loadPages(), loadHomePage(), loadAddresses(), loadExtensionBlocks(),
            admin ? loadFooter() : null, admin ? loadFooterComponents() : []]);
        const schemas = Object.fromEntries([...components, ...extensionSchemas(extensions), ...footerComponents].map(schema => [schema.type, schema]));
        return { page, schemas, forms, media, icons, addresses, view: openingView(page, site, askedView), footer: footer ? footerOf(footer) : null };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The draft as it is now, saved — the server answers its new version and state. Only when it was changed. */
export const draftSaved = createAsyncThunk('editor/save', async (_, { getState, rejectWithValue }) => {
    const { page } = getState().editor;
    try {
        return await savePage(page.id, { translations: page.translations, content: page.content, postDate: page.postDate ?? null, version: page.version });
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
}, { condition: (_, { getState }) => getState().editor.dirty });

/**
 * One save after the other: each starts once the one before is in the store — so the version it sends is the newest
 * (the server refuses an older one). Resolves when this save is done or failed.
 */
let saving = Promise.resolve();

export const saveDraft = () => (dispatch) => {
    saving = saving.then(() => dispatch(draftSaved()));
    return saving;
};

/** The media again (newly uploaded ones: their names in the side panel). */
export const loadEditorMedia = request('editor/media', () => loadMedia());

/** The addresses again: which pages show them changes with every save. */
export const refreshAddresses = request('editor/addresses', () => loadAddresses());

/** The accessibility hints of a view; without them the editor works as before. */
export const loadHints = createAsyncThunk('editor/hints', async ({ pageId, view }) => ({ view, hints: await loadPageHints(pageId, view) }));

/** Whether an admin switched on the AI check — without it the editor is as before. */
export const loadAi = createAsyncThunk('editor/ai', () => loadAiStatus());

/** The name of the website typed in the header (it applies to every page). */
export const saveSiteName = request('editor/siteName', (name, { getState }) => saveSite({ ...getState().site.site, name }));

/** Another logo for the whole website. */
export const chooseLogo = request('editor/logo', async (mediaId) => {
    const design = await loadDesign();
    return saveDesign({ ...design, logoId: mediaId });
});

/** A field of an address typed in the side panel: saved for the whole website. */
export const changeAddress = request('editor/address', ({ address, field, value }) => {
    const values = Object.fromEntries(ADDRESS_FIELDS.map(name => [name, address[name] ?? '']));
    values[field] = value.trim();
    return saveAddress(address.id, values);
});

/** A new, empty address. */
export const createAddressFor = request('editor/addressNew', () => createAddress({ name: '' }));

export const removeAddress = request('editor/addressRemove', (id) => deleteAddress(id));

/** A map picture of an address — the only moment anything is loaded from OpenStreetMap. */
export const makeMap = request('editor/map', ({ address, view }) => createMap(address, view));
