import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { MENU, PAGE_TYPE } from '../../../shared/contracts.js';
import { addToMainMenu, createPage, deletePageTemplate, loadMenu, loadPages, loadPageTemplates } from './PageControl.js';

// own file next to PageControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** The templates to start from; without them the dialog still makes empty pages. */
export const loadNewPageTemplates = createAsyncThunk('newPage/templates', () => loadPageTemplates());

/** The main menu, to place the page in (the menus are the admins'); without it the page can still be its own entry. */
export const loadNewPageMenu = createAsyncThunk('newPage/menu', () => loadMenu(MENU.MAIN));

/** With areas (ticket #34): the pages of the areas (the server sends only these) — the new page goes below one of them. */
export const loadNewPageParents = createAsyncThunk('newPage/parents', () => loadPages());

/** An own template deleted; the templates loaded again. */
export const removePageTemplate = createAsyncThunk('newPage/removeTemplate', async (id, { dispatch, rejectWithValue }) => {
    try {
        await deletePageTemplate(id);
        await dispatch(loadNewPageTemplates());
        return null;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The entry of the main menu for the new page, at the place chosen in the dialog: errorInfo when it did not work, else null. */
async function putIntoMenu(page, language, { draft: { menu, title }, mainMenu }) {
    const below = menu !== 'main';
    const parent = below ? mainMenu[Number(menu)] : null;
    const parentGone = errorInfo(null, 'pages.new.parentGone');
    if (below && !parent) {
        return parentGone;
    }
    try {
        const added = await addToMainMenu(page.id, language, title.trim(), parent);
        return added ? null : parentGone;
    } catch (err) {
        return errorInfo(err);
    }
}

/**
 * The page made from the draft, in language — and an entry of the main menu where chosen. The page counts as created also
 * when only its entry did not work: meta.menuError says why (errorInfo, else null).
 */
export const createNewPage = createAsyncThunk('newPage/create', async (language, { getState, fulfillWithValue, rejectWithValue }) => {
    // as it was when "Anlegen" was clicked
    const { draft, mainMenu } = getState().newPage;
    const { type, title, slug, menu, template, areaPage } = draft;
    try {
        // with areas the server puts the page into the menu below areaPage itself
        const page = await createPage({ type, translations: { [language]: { slug, title: title.trim() } }, template: template || null,
            areaPage: areaPage || null });
        let menuError = null;
        if (!areaPage && menu !== 'none' && type === PAGE_TYPE.PAGE) {
            menuError = await putIntoMenu(page, language, { draft, mainMenu });
        }
        return fulfillWithValue(page, { menuError });
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
