import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { MENU, PAGE_TYPE } from '../../../shared/contracts.js';
import { addToMainMenu, createPage, deletePageTemplate, loadMenu, loadPageTemplates } from './PageControl.js';

// own file next to PageControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** The templates to start from; without them the dialog still makes empty pages. */
export const loadNewPageTemplates = createAsyncThunk('newPage/templates', () => loadPageTemplates());

/** The main menu, to place the page in (the menus are the admins'); without it the page can still be its own entry. */
export const loadNewPageMenu = createAsyncThunk('newPage/menu', () => loadMenu(MENU.MAIN));

/** An own template deleted; the templates loaded again. */
export const removePageTemplate = createAsyncThunk('newPage/removeTemplate', async (id, { dispatch }) => {
    await deletePageTemplate(id);
    await dispatch(loadNewPageTemplates());
});

/** The page made from the draft, in language — and an entry of the main menu where chosen. */
export const createNewPage = createAsyncThunk('newPage/create', async (language, { getState, rejectWithValue }) => {
    const { type, title, slug, menu, template } = getState().newPage.draft;
    try {
        const page = await createPage({ type, translations: { [language]: { slug, title: title.trim() } }, template: template || null });
        if (menu !== 'none' && type === PAGE_TYPE.PAGE) {
            await addToMainMenu(page.id, language, title.trim(), menu === 'main' ? null : Number(menu));
        }
        return page;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
