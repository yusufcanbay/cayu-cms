import store from '../../../store/Store.js';
import { get as apiGet } from '../../../shared/services/Action.js';
import { countFailed, counted, loaded, loadFailed, loadStarted, opened, viewChanged } from '../entity/AuditSlice.js';
import { auditQuery } from '../entity/AuditEvents.js';

const AUDIT = '/api/admin/audit';

// answers of an older request (the filter changed meanwhile) are dropped: the page and the number each by their own
let pageRequest = 0;
let countRequest = 0;

/** The page of the log, and the number of entries again when the filters changed (sorting and pages do not change it). */
export async function loadAudit(recount) {
    const request = ++pageRequest;
    const { filters, query } = auditQuery(store.getState().audit);
    store.dispatch(loadStarted(recount));
    if (recount) {
        countAudit(filters);
    }
    try {
        const { data } = await apiGet(`${AUDIT}?${query}`);
        if (request === pageRequest) {
            store.dispatch(loaded(data));
        }
    } catch {
        if (request === pageRequest) {
            store.dispatch(loadFailed());
        }
    }
}

async function countAudit(filters) {
    const request = ++countRequest;
    try {
        const { data } = await apiGet(`${AUDIT}/count?${filters}`);
        if (request === countRequest) {
            store.dispatch(counted(data));
        }
    } catch {
        if (request === countRequest) {
            store.dispatch(countFailed());
        }
    }
}

/** The log opened: without the filters of last time, first page, counted again. */
export function openAudit() {
    store.dispatch(opened());
    return loadAudit(true);
}

/** Search, filter, sorting, page or size changed in the page: taken over and loaded again. */
export function changeAuditView(changes, recount) {
    store.dispatch(viewChanged(changes));
    return loadAudit(recount);
}
