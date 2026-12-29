import store from '../../../store/Store.js';
import { publicPath } from '../../../shared/utils/views.js';

/** What the dialog for a link target needs of the website: its pages, its main language and the path each page has. */
export function siteLinks() {
    const { site, homePageId } = store.getState().site;
    return { pages: store.getState().pages.list, language: site.defaultLanguage, pathOf: (page) => publicPath(page, site.defaultLanguage, homePageId) };
}
