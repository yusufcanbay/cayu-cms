import store from '../../../store/Store.js';
import { checkPreview } from '../../../shared/services/AxeCheck.js';
import { newProblems } from '../../../shared/utils/axeProblems.js';
import { loadWebsitePreview } from '../../pages/control/PageControl.js';
import { cssPageChecked, cssSiteCheckFailed, cssSiteCheckFinished, cssSiteCheckStarted } from '../entity/CssSiteCheckSlice.js';

/** The page in the frame, loaded with its stylesheets (the load event waits for them). */
function shown(frame, html) {
    return new Promise((resolve) => {
        frame.addEventListener('load', () => resolve(frame.contentDocument), { once: true });
        frame.srcdoc = html;
    });
}

/** One page: checked without the own CSS (its stylesheet switched off) and with it — what it adds. */
async function checkPage(frame, page) {
    const doc = await shown(frame, await loadWebsitePreview(page.pageId, page.view));
    const custom = doc.querySelector('link[href*="/custom.css"]')?.sheet;
    if (!custom) {
        return [];
    }
    // the sheet, not the <link>: a link switched on again loads its file anew, later — axe would measure without the CSS
    custom.disabled = true;
    const before = await checkPreview(doc);
    custom.disabled = false;
    const after = await checkPreview(doc);
    return newProblems(before, after);
}

/**
 * Every page in every view (as the accessibility page lists them) one after another in the hidden frame — the preview links the stored custom.css
 * while it is switched on. The pages come as the editor preview shows them, drafts included.
 */
export async function checkAllPages(frame, pages) {
    store.dispatch(cssSiteCheckStarted(pages.length));
    try {
        for (const page of pages) {
            const problems = await checkPage(frame, page);
            store.dispatch(cssPageChecked({ page, problems }));
        }
        store.dispatch(cssSiteCheckFinished());
    } catch {
        // axe-core could not run or a page did not load: said on the card, the other hints of the page stay
        store.dispatch(cssSiteCheckFailed());
    }
}
