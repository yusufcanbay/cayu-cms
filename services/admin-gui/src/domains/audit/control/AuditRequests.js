import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { get as apiGet } from '../../../shared/services/Action.js';
import { auditQuery } from '../entity/AuditEvents.js';

const AUDIT = '/api/admin/audit';

// own file next to AuditControl: the slice needs these for its extraReducers, AuditControl needs the slice — one file would be a cycle

/** One page of the log, by the filters, sorting and page in the store. Pending, done and failed come as actions of their own. */
export const loadAuditPage = createAsyncThunk('audit/loadPage', async (_, { getState, signal }) => {
    const { query } = auditQuery(getState().audit);
    const { data } = await apiGet(`${AUDIT}?${query}`, { signal });
    return data;
});

/** The number of entries by the filters (sorting and pages do not change it). */
export const countAudit = createAsyncThunk('audit/count', async (_, { getState, signal }) => {
    const { filters } = auditQuery(getState().audit);
    const { data } = await apiGet(`${AUDIT}/count?${filters}`, { signal });
    return data;
});
