import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { createCategory, loadEvents, removeCategory, removeEvent, renameCategory, saveEvent } from '../control/EventsRequests.js';
import { draftOf, emptyDraft, toggled } from './EventModel.js';

/**
 * The page of the dates (ticket #32): the list as the server sends it, the categories, scope = which the person may use ({ all, categories }), message { key, values }, error: errorInfo;
 * dialog: the open dialog of a date ({ draft, saving }) or null — the draft lives here, the fields hold none;
 * request: the list asked for last — every change loads it again, only the newest answer counts.
 */
const initialState = { loading: true, list: [], categories: [], scope: { all: false, categories: [] }, dialog: null, message: null, error: null, request: null };

function said(state, key, values) {
    state.message = { key, values };
    state.error = null;
}

function failed(state, { payload }) {
    state.error = payload;
}

const eventsSlice = createSlice({
    name: 'events',
    initialState,
    reducers: {
        /** The page opened (again): nothing left of the last time. */
        eventsPageOpened: (state) => {
            Object.assign(state, { dialog: null, message: null, error: null });
        },
        /** "Neuer Termin" ({ views, day }) or a date of the list ({ event, views }). */
        eventDialogOpened: (state, { payload: { event, views, day } }) => {
            const draft = event ? draftOf(event, views) : emptyDraft(views, day);
            state.dialog = { draft, saving: false };
            state.error = null;
        },
        /** Fields of the date typed or chosen: { startDate: … }, { repeat: 'WEEKLY' } … */
        draftChanged: (state, { payload }) => {
            Object.assign(state.dialog.draft, payload);
            // a repeated date is on one day: "Ende" would read as "until when" — the last time has its own field
            if (payload.repeat) {
                state.dialog.draft.endDate = '';
            }
        },
        /** A text of one language view typed: { view, field: 'title' | 'place' | 'note', value }. */
        draftTextChanged: (state, { payload: { view, field, value } }) => {
            state.dialog.draft.texts[view][field] = value;
        },
        draftCategoryToggled: (state, { payload: id }) => {
            state.dialog.draft.categories = toggled(state.dialog.draft.categories, id);
        },
        eventDialogClosed: (state) => {
            state.dialog = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadEvents.pending, (state, { meta }) => {
                state.request = meta.requestId;
            })
            .addCase(loadEvents.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId !== state.request) {
                    return;
                }
                state.loading = false;
                state.list = payload.events;
                state.categories = payload.categories;
                state.scope = payload.scope;
            })
            .addCase(loadEvents.rejected, (state, action) => {
                if (action.meta.requestId !== state.request) {
                    return;
                }
                state.loading = false;
                failed(state, action);
            })
            .addCase(saveEvent.pending, (state) => {
                state.dialog.saving = true;
            })
            .addCase(saveEvent.fulfilled, (state, { payload }) => {
                state.dialog = null;
                said(state, 'events.saved', payload);
            })
            // the dialog stays open with what was typed, the reason above it
            .addCase(saveEvent.rejected, (state, action) => {
                state.dialog.saving = false;
                failed(state, action);
            })
            .addCase(removeEvent.fulfilled, (state, { payload }) => said(state, 'events.removed', payload))
            .addCase(removeEvent.rejected, failed)
            .addCase(createCategory.fulfilled, (state, { payload }) => said(state, 'events.categoryCreated', payload))
            .addCase(createCategory.rejected, failed)
            .addCase(renameCategory.fulfilled, (state, { payload }) => said(state, 'events.categoryRenamed', payload))
            .addCase(renameCategory.rejected, failed)
            .addCase(removeCategory.fulfilled, (state, { payload }) => said(state, 'events.categoryRemoved', payload))
            .addCase(removeCategory.rejected, failed);
    },
});

/** The categories the person may put a date into: all, or their own. */
export const choosableCategories = (categories, scope) => (scope.all ? categories : categories.filter(category => scope.categories.includes(category.id)));

export const { eventsPageOpened, eventDialogOpened, draftChanged, draftTextChanged, draftCategoryToggled, eventDialogClosed } = eventsSlice.actions;
export default eventsSlice.reducer;
