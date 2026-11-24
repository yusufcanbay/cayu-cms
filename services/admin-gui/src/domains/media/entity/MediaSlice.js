import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadLibrary, uploadToLibrary } from '../control/MediaRequests.js';

/** The media by id, in the order the server sends them (newest first). */
const mediaAdapter = createEntityAdapter();

/**
 * The media library: the media, an upload running, message { key, values }, errors: of the upload ({ name, tooLarge,
 * info }) or of loading ({ info }).
 */
const initialState = mediaAdapter.getInitialState({ loading: true, busy: false, message: null, errors: [] });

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
            .addCase(loadLibrary.fulfilled, (state, { payload: media }) => {
                state.loading = false;
                mediaAdapter.setAll(state, media);
            })
            .addCase(loadLibrary.rejected, (state, { payload }) => {
                state.loading = false;
                state.errors = [{ info: payload }];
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
