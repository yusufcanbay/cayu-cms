import store from '../../../store/Store.js';
import { opened, viewChanged } from '../entity/AuditSlice.js';
import { countAudit, loadAuditPage } from './AuditRequests.js';

// the requests still running: a newer one stops them (the slice also takes only the answer of the newest)
let pageRequest = null;
let countRequest = null;

/** The page of the log, and the number of entries again when the filters changed (sorting and pages do not change it). */
export function loadAudit(recount) {
    pageRequest?.abort();
    pageRequest = store.dispatch(loadAuditPage());
    if (recount) {
        countRequest?.abort();
        countRequest = store.dispatch(countAudit());
    }
    return pageRequest;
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
