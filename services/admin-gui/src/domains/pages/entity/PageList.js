import { PAGE_STATUS } from '../../../shared/contracts.js';
import { isNotOnline } from './PagesSlice.js';

/** The address the red number at "Seiten" leads to: only the pages not (completely) online. */
export const NOT_ONLINE_FILTER = 'not-online';

/** Whether an address of the page list asks for the pages not online only (?filter=not-online). */
export const asksNotOnline = (search) => new URLSearchParams(search).get('filter') === NOT_ONLINE_FILTER;

/** The address of the page list with or without the filter. */
export function listAddress(notOnlineOnly) {
    if (notOnlineOnly) {
        return `/admin/pages?filter=${NOT_ONLINE_FILTER}`;
    }
    return '/admin/pages';
}

/** The status shown in the list: draft, online with changes not online yet, or online. */
export function pageStatus(page) {
    if (page.status === PAGE_STATUS.DRAFT) {
        return 'draft';
    }
    if (page.unpublishedChanges) {
        return 'changed';
    }
    return 'published';
}

/** A language view of a page in the list: online, texts missing (how many), or not online yet. */
export function viewState(state) {
    if (state.published) {
        return { kind: 'published', missing: 0 };
    }
    if (state.missing.length > 0) {
        return { kind: 'missing', missing: state.missing.length };
    }
    return { kind: 'notPublished', missing: 0 };
}

/** The pages the list shows, and those not (completely) online (for the filter and its number). */
export function listedPages(pages, notOnlineOnly) {
    const notOnline = pages.filter(isNotOnline);
    if (notOnlineOnly) {
        return { shown: notOnline, notOnline };
    }
    return { shown: pages, notOnline };
}

/** The pages (by id) that link to a page, those still there, in their order. */
export const linkingPages = (ids, pages) => ids.map(id => pages.find(candidate => candidate.id === id)).filter(Boolean);
