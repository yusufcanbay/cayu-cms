import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openTemplatePreview, showTemplatePage } from '../control/SiteTemplateRequests.js';

/** The widths the preview shows a template in: as on a computer, as on a phone. */
export const PREVIEW_WIDTHS = ['wide', 'phone'];

/**
 * The preview of a template: the template, its pages, path of the page asked for, html of the page shown (shown: its request), width, available: it can be
 * taken (empty website), error: errorInfo. requestId: only the page asked for last is shown.
 */
const initialState = { loading: true, template: null, pages: [], path: '/', html: '', shown: null, requestId: null, width: PREVIEW_WIDTHS[0],
    available: false, error: null };

const templatePreviewSlice = createSlice({
    name: 'templatePreview',
    initialState,
    reducers: {
        widthChosen: (state, { payload: width }) => {
            state.width = width;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openTemplatePreview.pending, () => initialState)
            .addCase(openTemplatePreview.fulfilled, (state, { payload: { template, pages, available } }) => {
                Object.assign(state, { loading: false, template, pages, available });
            })
            .addCase(openTemplatePreview.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            .addCase(showTemplatePage.pending, (state, { meta }) => {
                Object.assign(state, { path: meta.arg.path, requestId: meta.requestId, error: null });
            })
            .addCase(showTemplatePage.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId === state.requestId) {
                    Object.assign(state, { html: payload, shown: meta.requestId });
                }
            })
            .addCase(showTemplatePage.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.requestId) {
                    state.error = payload;
                }
            });
    },
});

export const { widthChosen } = templatePreviewSlice.actions;
export default templatePreviewSlice.reducer;
