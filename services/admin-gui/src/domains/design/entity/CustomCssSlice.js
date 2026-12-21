import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadCustomCss, openCustomCss, saveCustomCss } from '../control/CustomCssRequests.js';
import { previewChoice } from './DesignDraft.js';

/**
 * Own CSS for experts (ticket #20): saved = as on the server, draft = as typed, shown = the CSS the preview shows (taken with „Vorschau
 * aktualisieren“, not on every key), preview = page and view of the preview, message: text key, error: errorInfo (details.line: where),
 * check = the accessibility check of the preview with the CSS shown: state (CHECK), problems (entity/cssCheck.js newProblems).
 */
/** Where the check of the preview is: nothing to check (no CSS shown), running, done, failed (axe-core could not run). */
export const CHECK = { NONE: 'none', RUNNING: 'running', DONE: 'done', FAILED: 'failed' };

const initialState = { loading: true, saved: null, draft: null, shown: '', preview: { pageId: null, view: null }, saving: false, message: null,
    error: null, check: { state: CHECK.NONE, problems: [] } };

/** Something typed or switched that is not saved yet. */
export const isDirty = (state) => Boolean(state.draft && state.saved)
    && (state.draft.css !== state.saved.css || state.draft.active !== state.saved.active);

/** The line an error of the server names (customCss.forbidden, customCss.controlCharacter), else null. */
export const errorLine = (error) => {
    const line = Number(error?.details?.line);
    return line > 0 ? line : null;
};

const customCssSlice = createSlice({
    name: 'customCss',
    initialState,
    reducers: {
        cssTyped: (state, { payload: css }) => {
            state.draft.css = css;
            state.message = null;
        },
        cssSwitchToggled: (state, { payload: active }) => {
            state.draft.active = active;
            state.message = null;
        },
        /** The preview shows what is typed now. */
        cssPreviewed: (state) => {
            state.shown = state.draft.css;
        },
        /** Back to what is saved. */
        cssDiscarded: (state) => {
            state.draft = { ...state.saved };
            state.shown = state.saved.css;
            state.message = null;
            state.error = null;
        },
        cssCheckStarted: (state) => {
            state.check = { state: CHECK.RUNNING, problems: [] };
        },
        cssCheckFinished: (state, { payload: problems }) => {
            state.check = { state: CHECK.DONE, problems };
        },
        cssCheckFailed: (state) => {
            state.check = { state: CHECK.FAILED, problems: [] };
        },
        /** No CSS in the preview (empty or switched off): nothing to check. */
        cssCheckCleared: (state) => {
            state.check = { state: CHECK.NONE, problems: [] };
        },
        /** A link of the website clicked in the preview: that page in that view. */
        cssPreviewMoved: (state, { payload: { pageId, view } }) => {
            state.preview = { pageId, view };
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadCustomCss.fulfilled, (state, { payload }) => {
                state.saved = payload;
            })
            .addCase(openCustomCss.pending, () => initialState)
            .addCase(openCustomCss.fulfilled, (state, { payload: { saved, site, homeId, pages } }) => {
                Object.assign(state, { loading: false, saved, draft: { ...saved }, shown: saved.css, preview: previewChoice(pages, homeId, site) });
            })
            .addCase(openCustomCss.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            .addCase(saveCustomCss.pending, (state) => {
                Object.assign(state, { saving: true, message: null, error: null });
            })
            .addCase(saveCustomCss.fulfilled, (state, { payload }) => {
                Object.assign(state, { saving: false, saved: payload, draft: { ...payload }, shown: payload.css,
                    message: payload.active ? 'design.css.savedOn' : 'design.css.savedOff' });
            })
            .addCase(saveCustomCss.rejected, (state, { payload }) => {
                Object.assign(state, { saving: false, error: payload });
            });
    },
});

export const { cssTyped, cssSwitchToggled, cssPreviewed, cssDiscarded, cssPreviewMoved, cssCheckStarted, cssCheckFinished, cssCheckFailed, cssCheckCleared }
    = customCssSlice.actions;
export default customCssSlice.reducer;
