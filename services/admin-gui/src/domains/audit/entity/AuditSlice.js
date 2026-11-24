import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { countAudit, loadAuditPage } from '../control/AuditRequests.js';

/** The columns sorted by the server (the "what" is made in the admin from the texts and cannot be sorted there). */
export const TIME = 'time';
export const PERSON = 'person';

/** Text key shown when the log or its number could not be loaded. */
const LOAD_ERROR = 'errors.load';

/**
 * The filters, the page and the answers of the log. Opened again, the log starts fresh: the search field of the table is empty then.
 * pageRequest/countRequest: the id of the newest request — the answer of an older one (the filter changed meanwhile) is dropped.
 */
const initialState = { loading: true, counting: true, events: [], total: 0, page: 0, size: 20, sort: TIME, dir: 'desc',
    q: '', type: '', action: '', error: null, pageRequest: null, countRequest: null };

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
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadAuditPage.pending, (state, { meta }) => {
                state.loading = true;
                state.error = null;
                state.pageRequest = meta.requestId;
            })
            .addCase(loadAuditPage.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId === state.pageRequest) {
                    state.loading = false;
                    state.events = payload;
                }
            })
            .addCase(loadAuditPage.rejected, (state, { meta }) => {
                if (meta.requestId === state.pageRequest) {
                    state.loading = false;
                    state.error = LOAD_ERROR;
                }
            })
            .addCase(countAudit.pending, (state, { meta }) => {
                state.counting = true;
                state.countRequest = meta.requestId;
            })
            .addCase(countAudit.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId === state.countRequest) {
                    state.counting = false;
                    state.total = payload;
                }
            })
            .addCase(countAudit.rejected, (state, { meta }) => {
                if (meta.requestId === state.countRequest) {
                    state.counting = false;
                    state.error = LOAD_ERROR;
                }
            });
    },
});

export const { opened, viewChanged } = auditSlice.actions;
export default auditSlice.reducer;
