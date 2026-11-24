import { isEasy, pageTitle } from '../../../shared/utils/views.js';
import { PAGE_STATUS } from '../../../shared/contracts.js';

/** Where an entry leads: to a page, or to a link (an address typed). */
export const TARGET_PAGE = 'page';
export const TARGET_URL = 'url';

/** A new entry: no page, no link, no labels yet — its page is chosen next. */
export const newEntry = () => ({ labels: {}, pageId: null, url: null });

/** Where the entry leads now: a link only when it has one (an empty one too) and no page. */
export function targetOf(item) {
    if (!item.pageId && item.url != null) {
        return TARGET_URL;
    }
    return TARGET_PAGE;
}

/** The entry changed to lead to a page or a link: the other one goes (a link starts empty). */
export function withTarget(item, target) {
    if (target === TARGET_URL) {
        item.pageId = null;
        item.url = item.url ?? '';
    } else {
        item.url = null;
    }
}

/** A page chosen: it replaces a link, and empty labels get the page's titles (not those of easy language). */
export function withPage(item, page) {
    item.pageId = page?.id ?? null;
    item.url = null;
    for (const [view, translation] of Object.entries(page?.translations ?? {})) {
        if (!isEasy(view) && !item.labels[view]) {
            item.labels[view] = translation.title;
        }
    }
}

/** Name of an entry in the admin: its label, else the page's title, else the link. */
export function entryName(item, pages, language) {
    const page = pages.find(candidate => candidate.id === item.pageId);
    let title = '';
    if (page) {
        title = pageTitle(page, language);
    }
    return item.labels[language]?.trim() || title || item.url || '…';
}

/** The entry leads to a page that is not online: the website leaves it out until the page is published. */
export function leadsToDraft(item, pages) {
    if (!item.pageId) {
        return false;
    }
    return pages.find(page => page.id === item.pageId)?.status === PAGE_STATUS.DRAFT;
}
