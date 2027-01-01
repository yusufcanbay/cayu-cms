import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openDesign, saveDesignDraft } from '../control/DesignRequests.js';
import { CUSTOM, LOW_CONTRAST, differs, previewChoice, withColors } from './DesignDraft.js';

/**
 * The design page: the draft (the preview shows it), saved: the design as on the website, the colours and themes, the page and view the preview
 * shows, savedAt: when it was saved last (the preview is drawn again then), previewError: errorInfo when the preview could not be loaded, message: key, error: errorInfo.
 */
const initialState = { loading: true, draft: null, saved: null, colors: [], themes: [], preview: { pageId: null, view: null }, saving: false,
    savedAt: null, previewError: null, message: null, error: null };

/** Something chosen that is not applied yet. */
export const isDirty = (state) => Boolean(state.draft && state.saved) && differs(state.draft, state.saved);

/** A change of the colours: taken, or left out with the message that the contrast would be too weak. */
function colorsChanged(state, changes) {
    const { design, computed, rejected } = withColors(state.draft, changes);
    state.draft = design;
    state.message = null;
    state.previewError = null;
    if (rejected) {
        state.error = LOW_CONTRAST;
    } else if (computed) {
        state.error = null;
    }
}

const designSlice = createSlice({
    name: 'design',
    initialState,
    reducers: {
        /** One choice of the design (theme, scheme, navigation, corners, logo …); another main colour computes the palettes anew. */
        designChanged: (state, { payload: { key, value } }) => {
            if (key === 'color' && state.draft.accentColor) {
                colorsChanged(state, { color: value });
                return;
            }
            state.draft[key] = value;
            state.message = null;
            state.previewError = null;
        },
        customColorChosen: (state, { payload: color }) => {
            colorsChanged(state, { color: CUSTOM, customColor: color });
        },
        /** A second colour for the accent tiles (null = automatic, from the main colour). */
        accentChosen: (state, { payload: color }) => {
            colorsChanged(state, { accentColor: color });
        },
        /** A link of the website clicked in the preview: that page in that view. */
        previewMoved: (state, { payload: { pageId, view } }) => {
            state.preview = { pageId, view };
            state.previewError = null;
        },
        previewFailed: (state, { payload: error }) => {
            state.previewError = error;
        },
        previewRetried: (state) => {
            state.previewError = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openDesign.pending, () => initialState)
            .addCase(openDesign.fulfilled, (state, { payload: { design, colors, themes, site, homeId, pages } }) => {
                Object.assign(state, { loading: false, draft: design, saved: design, colors, themes, preview: previewChoice(pages, homeId, site) });
            })
            .addCase(openDesign.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            .addCase(saveDesignDraft.pending, (state) => {
                Object.assign(state, { saving: true, message: null, error: null, previewError: null });
            })
            .addCase(saveDesignDraft.fulfilled, (state, { payload: design, meta }) => {
                Object.assign(state, { saving: false, draft: design, saved: design, message: 'design.saved', savedAt: meta.requestId });
            })
            .addCase(saveDesignDraft.rejected, (state, { payload }) => {
                Object.assign(state, { saving: false, error: payload });
            });
    },
});

export const { designChanged, customColorChosen, accentChosen, previewFailed, previewMoved, previewRetried } = designSlice.actions;
export default designSlice.reducer;
