import { createSlice } from '../../../libs/redux-toolkit.esm.js';

/** The columns sorted by the server (the "what" is made in the admin from the texts and cannot be sorted there). */
export const TIME = 'time';
export const PERSON = 'person';

/** Text key shown when the log or its number could not be loaded. */
const LOAD_ERROR = 'errors.load';

/** The filters, the page and the answers of the log. Opened again, the log starts fresh: the search field of the table is empty then. */
const initialState = { loading: true, counting: true, events: [], total: 0, page: 0, size: 20, sort: TIME, dir: 'desc',
    q: '', type: '', action: '', error: null };

const auditSlice = createSlice({
    name: 'audit',
    initialState,
    reducers: {
        opened: () => initialState,
        /** Search, filter, sorting, page or size changed — another filter, sorting or size starts on the first page again. */
        viewChanged: (state, { payload }) => {
            Object.assign(state, payload);
            state.page = payload.page ?? 0;
        },
        loadStarted: (state, { payload: recount }) => {
            state.loading = true;
            state.counting = recount || state.counting;
            state.error = null;
        },
        loaded: (state, { payload: events }) => {
            state.loading = false;
            state.events = events;
        },
        loadFailed: (state) => {
            state.loading = false;
            state.error = LOAD_ERROR;
        },
        counted: (state, { payload: total }) => {
            state.counting = false;
            state.total = total;
        },
        countFailed: (state) => {
            state.counting = false;
            state.error = LOAD_ERROR;
        },
    },
});

export const { opened, viewChanged, loadStarted, loaded, loadFailed, counted, countFailed } = auditSlice.actions;
export default auditSlice.reducer;
