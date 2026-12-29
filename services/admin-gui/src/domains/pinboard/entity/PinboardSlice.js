import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadNotes, removeNote, saveNote } from '../control/PinboardRequests.js';
import { draftOf, emptyDraft } from './PinboardModel.js';

/**
 * The page of the pinboard (ticket #55): the list as the server sends it, message { key, values }, error: errorInfo;
 * dialog: the open dialog of a note ({ draft, saving }) or null — the draft lives here, the fields hold none;
 * request: the list asked for last — every change loads it again, only the newest answer counts.
 */
const initialState = { loading: true, list: [], dialog: null, message: null, error: null, request: null };

function said(state, key, values) {
    state.message = { key, values };
    state.error = null;
}

function failed(state, { payload }) {
    state.error = payload;
}

const pinboardSlice = createSlice({
    name: 'pinboard',
    initialState,
    reducers: {
        /** The page opened (again): nothing left of the last time. */
        pinboardPageOpened: (state) => {
            Object.assign(state, { dialog: null, message: null, error: null });
        },
        /** "Neuer Aushang" (note null) or a note of the list; now: the moment, for the suggested last day. */
        noteDialogOpened: {
            reducer: (state, { payload: draft }) => {
                state.dialog = { draft, saving: false };
                state.error = null;
            },
            prepare: ({ note, views, now }) => ({ payload: note ? draftOf(note, views, now) : emptyDraft(views, now) }),
        },
        /** Fields of the note typed or chosen: { visibleUntil: … }, { imageId: … } … */
        draftChanged: (state, { payload }) => {
            Object.assign(state.dialog.draft, payload);
        },
        /** A text of one language view typed: { view, field: 'title' | 'text', value }. */
        draftTextChanged: (state, { payload: { view, field, value } }) => {
            state.dialog.draft.texts[view][field] = value;
        },
        noteDialogClosed: (state) => {
            state.dialog = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadNotes.pending, (state, { meta }) => {
                state.request = meta.requestId;
            })
            .addCase(loadNotes.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId !== state.request) {
                    return;
                }
                state.loading = false;
                state.list = payload;
            })
            .addCase(loadNotes.rejected, (state, action) => {
                if (action.meta.requestId !== state.request) {
                    return;
                }
                state.loading = false;
                failed(state, action);
            })
            .addCase(saveNote.pending, (state) => {
                state.dialog.saving = true;
            })
            .addCase(saveNote.fulfilled, (state, { payload }) => {
                state.dialog = null;
                said(state, 'pinboard.saved', payload);
            })
            // the dialog stays open with what was typed, the reason above it
            .addCase(saveNote.rejected, (state, action) => {
                state.dialog.saving = false;
                failed(state, action);
            })
            .addCase(removeNote.fulfilled, (state, { payload }) => said(state, 'pinboard.removed', payload))
            .addCase(removeNote.rejected, failed);
    },
});

export const { pinboardPageOpened, noteDialogOpened, draftChanged, draftTextChanged, noteDialogClosed } = pinboardSlice.actions;
export default pinboardSlice.reducer;
