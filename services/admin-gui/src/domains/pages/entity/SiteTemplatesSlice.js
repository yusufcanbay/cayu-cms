import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { applyChosenTemplate, openSiteTemplates, removeTemplate, saveWebsiteAsTemplate, uploadTemplate, workOnTemplate } from '../control/SiteTemplateRequests.js';
import { currentTemplate, emptyBasics, saveForm } from './SiteTemplates.js';

/**
 * The website templates: the templates, available: the website is empty (one can be applied), current: key of the
 * template the website belongs to. On an empty website: chosen (key), the basics typed in for it, applying, applyError.
 * In the collection: the form to keep the website as a template, saving, uploading, message { key, values }, error.
 */
const initialState = { loading: true, available: false, templates: [], current: null, chosen: null, basics: emptyBasics(), applying: false,
    applyError: null, form: { name: '', description: '' }, saving: false, uploading: false, message: null, error: null };

/** A request of the collection started: the last message and error go. */
const started = (busy) => (state) => {
    Object.assign(state, { [busy]: true, message: null, error: null });
};

/** A request of the collection done: what it says. */
const done = (busy) => (state, { payload }) => {
    Object.assign(state, { [busy]: false, message: payload });
};

/** A request of the collection failed. */
const failed = (busy) => (state, { payload }) => {
    Object.assign(state, { [busy]: false, error: payload });
};

const siteTemplatesSlice = createSlice({
    name: 'siteTemplates',
    initialState,
    reducers: {
        /** A template chosen on an empty website (null: back to the choice): its basics start empty. */
        templateChosen: (state, { payload: key }) => {
            Object.assign(state, { chosen: key, basics: emptyBasics(), applyError: null });
        },
        basicsChanged: (state, { payload: { name, value } }) => {
            state.basics[name] = value;
        },
        /** Name or description of the template the website is kept as. */
        draftChanged: (state, { payload: { name, value } }) => {
            state.form[name] = value;
        },
        /** The WordPress import was opened: the last message goes. */
        importOpened: (state) => {
            state.message = null;
        },
    },
    extraReducers: (builder) => {
        builder
            // a request of the collection loads it again before it says what it did: its message comes after this
            .addCase(openSiteTemplates.pending, (state) => {
                Object.assign(state, { message: null, error: null });
            })
            .addCase(openSiteTemplates.fulfilled, (state, { payload: { available, templates, current } }) => {
                const own = currentTemplate(templates, current);
                Object.assign(state, { loading: false, available, templates, current: own?.key ?? null, form: saveForm(state.form, own) });
            })
            .addCase(openSiteTemplates.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, available: false, error: payload });
            })
            .addCase(applyChosenTemplate.pending, (state) => {
                Object.assign(state, { applying: true, applyError: null });
            })
            .addCase(applyChosenTemplate.fulfilled, (state) => {
                Object.assign(state, { applying: false, available: false, chosen: null });
            })
            .addCase(applyChosenTemplate.rejected, (state, { payload }) => {
                Object.assign(state, { applying: false, applyError: payload });
            })
            .addCase(saveWebsiteAsTemplate.pending, started('saving'))
            .addCase(saveWebsiteAsTemplate.fulfilled, done('saving'))
            .addCase(saveWebsiteAsTemplate.rejected, failed('saving'))
            .addCase(workOnTemplate.pending, started('saving'))
            // says nothing here: the admin goes on to the list of pages
            .addCase(workOnTemplate.fulfilled, (state) => {
                state.saving = false;
            })
            .addCase(workOnTemplate.rejected, failed('saving'))
            .addCase(uploadTemplate.pending, started('uploading'))
            .addCase(uploadTemplate.fulfilled, done('uploading'))
            .addCase(uploadTemplate.rejected, failed('uploading'))
            .addCase(removeTemplate.pending, started('saving'))
            .addCase(removeTemplate.fulfilled, done('saving'))
            .addCase(removeTemplate.rejected, failed('saving'));
    },
});

export const { templateChosen, basicsChanged, draftChanged, importOpened } = siteTemplatesSlice.actions;
export default siteTemplatesSlice.reducer;
