import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadChangeableMedia, loadLibrary, uploadToLibrary } from '../control/MediaRequests.js';

/** The media by id, in the order the server sends them (newest first). */
const mediaAdapter = createEntityAdapter();

/** Until the server said otherwise: no buttons to change or delete. */
const NONE_CHANGEABLE = { all: false, ids: [] };

/**
 * The media library: the media, an upload running, message { key, values }, errors: why files did not come in
 * ({ name, tooLarge, info }), loadError: errorInfo when the media could not be loaded; changeable: which files may be changed here ({ all, ids }, ticket #34);
 * request, changeableRequest: the newest requests — an older answer may lack the file uploaded last.
 */
const initialState = mediaAdapter.getInitialState({ loading: true, busy: false, message: null, errors: [], loadError: null, changeable: NONE_CHANGEABLE,
    request: null, changeableRequest: null });

const mediaSlice = createSlice({
    name: 'media',
    initialState,
    reducers: {
        /** The details dialog saved or deleted a medium (it is loaded again after). */
        mediumChanged: (state, { payload: { deleted, name } }) => {
            let key = 'media.saved';
            if (deleted) {
                key = 'media.deleted';
            }
            state.message = { key, values: { name } };
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadLibrary.pending, (state, { meta }) => {
                state.loadError = null;
                state.request = meta.requestId;
            })
            .addCase(loadLibrary.fulfilled, (state, { payload: media, meta }) => {
                if (meta.requestId === state.request) {
                    state.loading = false;
                    mediaAdapter.setAll(state, media);
                }
            })
            .addCase(loadLibrary.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    state.loading = false;
                    state.loadError = payload;
                }
            })
            .addCase(loadChangeableMedia.pending, (state, { meta }) => {
                state.changeableRequest = meta.requestId;
            })
            .addCase(loadChangeableMedia.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId === state.changeableRequest) {
                    state.changeable = payload;
                }
            })
            .addCase(loadChangeableMedia.rejected, (state, { meta }) => {
                if (meta.requestId === state.changeableRequest) {
                    state.changeable = NONE_CHANGEABLE;
                }
            })
            .addCase(uploadToLibrary.pending, (state) => {
                state.busy = true;
                state.message = null;
                state.errors = [];
            })
            .addCase(uploadToLibrary.fulfilled, (state, { payload: { count, errors } }) => {
                state.busy = false;
                state.errors = errors;
                state.message = null;
                if (count > 0) {
                    state.message = { key: 'media.uploaded', values: { count } };
                }
            })
            // uploadFiles reports each file itself; only a mistake in the code itself would end up here
            .addCase(uploadToLibrary.rejected, (state) => {
                state.busy = false;
            });
    },
});

/** The media as a list (the store keeps them by id). */
export const { selectAll: selectMedia } = mediaAdapter.getSelectors();

export const { mediumChanged } = mediaSlice.actions;
export default mediaSlice.reducer;
