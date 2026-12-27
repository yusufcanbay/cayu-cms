import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { slugify } from '../../../shared/utils/slug.js';
import { createNewPage, loadNewPageMenu, loadNewPageParents, loadNewPageTemplates, removePageTemplate } from '../control/NewPageRequests.js';

/** The errors of the server about the address: shown at the address, not above the dialog. */
const SLUG_ERRORS = ['page.slugTaken', 'page.slugReserved'];

/**
 * The dialog "Neue Seite": the draft (type, title, address — suggested from the title until edited —, template, place in
 * the main menu: 'main', 'none' or the index of a main entry; with areas the page it goes below: areaPage), the templates and the main menu to choose from, saving,
 * slugError: key of the text at the address, error: errorInfo.
 */
const initialState = { draft: { type: null, title: '', slug: '', slugEdited: false, template: '', menu: 'main', areaPage: '' }, templates: [], mainMenu: [], parents: [],
    saving: false, slugError: null, error: null, templatesRequest: null };

const newPageSlice = createSlice({
    name: 'newPage',
    initialState,
    reducers: {
        /** The dialog opened: an empty draft of a type, its place in the menu preset. */
        newPageOpened: (state, { payload: { type, menu } }) => ({ ...initialState, templates: state.templates, mainMenu: state.mainMenu, parents: state.parents,
            draft: { ...initialState.draft, type, menu } }),
        /** The title typed: the address follows it until it was edited itself. */
        newPageTitleTyped: (state, { payload: title }) => {
            state.draft.title = title;
            if (!state.draft.slugEdited) {
                state.draft.slug = slugify(title);
            }
        },
        newPageSlugTyped: (state, { payload: slug }) => {
            Object.assign(state.draft, { slug, slugEdited: true });
            state.slugError = null;
        },
        /** Type, template or place in the menu chosen. */
        newPageChosen: (state, { payload: { key, value } }) => {
            state.draft[key] = value;
        },
        newPageSlugRefused: (state, { payload: key }) => {
            state.slugError = key;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadNewPageTemplates.pending, (state, { meta }) => {
                state.templatesRequest = meta.requestId;
            })
            // an older list may still have the template deleted last
            .addCase(loadNewPageTemplates.fulfilled, (state, { payload: templates, meta }) => {
                if (meta.requestId === state.templatesRequest) {
                    state.templates = templates;
                }
            })
            // a late answer is the same: nothing in this dialog changes the menu before the page is made
            .addCase(loadNewPageMenu.fulfilled, (state, { payload: mainMenu }) => {
                state.mainMenu = mainMenu;
            })
            // a late answer is the same: nothing in this dialog changes the pages of the areas
            .addCase(loadNewPageParents.fulfilled, (state, { payload: pages }) => {
                state.parents = pages;
                state.draft.areaPage = state.draft.areaPage || (pages[0]?.id ?? '');
            })
            .addCase(removePageTemplate.pending, (state) => {
                state.error = null;
            })
            .addCase(removePageTemplate.fulfilled, (state) => {
                state.draft.template = '';
            })
            .addCase(removePageTemplate.rejected, (state, { payload }) => {
                state.error = payload;
            })
            .addCase(createNewPage.pending, (state) => {
                Object.assign(state, { saving: true, error: null, slugError: null });
            })
            .addCase(createNewPage.fulfilled, (state) => {
                state.saving = false;
            })
            .addCase(createNewPage.rejected, (state, { payload }) => {
                state.saving = false;
                if (SLUG_ERRORS.includes(payload.code)) {
                    state.slugError = `errors.${payload.code}`;
                } else {
                    state.error = payload;
                }
            });
    },
});

export const { newPageOpened, newPageTitleTyped, newPageSlugTyped, newPageChosen, newPageSlugRefused } = newPageSlice.actions;
export default newPageSlice.reducer;
