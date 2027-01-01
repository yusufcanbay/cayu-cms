// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));
vi.mock('../../../src/domains/pages/control/PageControl.js', async (importOriginal) => ({ ...await importOriginal(), loadWebsitePreview: vi.fn() }));
vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey) => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { loadWebsitePreview } from '../../../src/domains/pages/control/PageControl.js';
import { WebsitePreview } from '../../../src/domains/design/boundary/WebsitePreview.js';

const HOME = { pageId: 'home', view: 'de' };
const TEAM = { pageId: 'team', view: 'de' };
/** Which design the server draws the page with: another one once it is saved. */
const SAVED = 'saved-1';
const SAVED_AGAIN = 'saved-2';

/** Somewhere down the page (pixels). */
const SCROLLED = 700;

/** An answer of the server that comes when the test says so. */
function answerLater() {
    let answer;
    loadWebsitePreview.mockReturnValueOnce(new Promise((resolve, reject) => { answer = { resolve, reject }; }));
    return answer;
}

describe('WebsitePreview', () => {
    let frame;
    let failed;
    let preview;

    beforeEach(() => {
        vi.resetAllMocks();
        frame = document.createElement('iframe');
        failed = vi.fn();
        preview = new WebsitePreview({ loaded: vi.fn(), failed });
    });

    it('showsThePageAskedForLastAlsoWhenTheOlderAnswerComesLater', async () => {
        const home = answerLater();
        const team = answerLater();
        const first = preview.show(frame, HOME, SAVED);
        const second = preview.show(frame, TEAM, SAVED);
        team.resolve('<p>Team</p>');
        await second;
        home.resolve('<p>Start</p>');
        await first;
        expect(frame.srcdoc).toBe('<p>Team</p>');
    });

    it('asksOncePerPageAndAgainForAnotherDesignOrFrame', async () => {
        loadWebsitePreview.mockResolvedValue('<p>Start</p>');
        await preview.show(frame, HOME, SAVED);
        await preview.show(frame, HOME, SAVED);
        expect(loadWebsitePreview).toHaveBeenCalledTimes(1);
        await preview.show(frame, HOME, SAVED_AGAIN);
        expect(loadWebsitePreview).toHaveBeenCalledTimes(2);
        await preview.show(document.createElement('iframe'), HOME, SAVED_AGAIN);
        expect(loadWebsitePreview).toHaveBeenCalledTimes(3);
    });

    it('saysThatItCouldNotBeLoadedAndTriesAgainOnRequest', async () => {
        loadWebsitePreview.mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce('<p>Start</p>');
        await preview.show(frame, HOME, SAVED);
        expect(failed).toHaveBeenCalledWith(expect.objectContaining({ fallbackKey: 'design.previewFailed' }));
        // the message draws the page again: that alone does not ask the server once more
        await preview.show(frame, HOME, SAVED);
        expect(loadWebsitePreview).toHaveBeenCalledTimes(1);
        preview.forget();
        await preview.show(frame, HOME, SAVED);
        expect(frame.srcdoc).toBe('<p>Start</p>');
    });

    it('keepsThePlaceScrolledToForTheSamePageOnly', async () => {
        loadWebsitePreview.mockResolvedValue('<p>Seite</p>');
        const view = { scrollY: 0, scrollTo: vi.fn() };
        Object.defineProperty(frame, 'contentWindow', { value: view });
        const loaded = () => frame.dispatchEvent(new Event('load'));
        await preview.show(frame, HOME, SAVED);
        loaded();

        view.scrollY = SCROLLED;
        await preview.show(frame, HOME, SAVED_AGAIN);
        // a second choice before the first is drawn: the new document is still at its top
        view.scrollY = 0;
        await preview.show(frame, HOME, SAVED);
        loaded();
        expect(view.scrollTo).toHaveBeenLastCalledWith(expect.objectContaining({ top: SCROLLED }));

        view.scrollY = SCROLLED;
        await preview.show(frame, TEAM, SAVED);
        loaded();
        expect(view.scrollTo).toHaveBeenLastCalledWith(expect.objectContaining({ top: 0 }));
    });

    it('doesNotReportAFailureOfAPageNoLongerAskedFor', async () => {
        const home = answerLater();
        const first = preview.show(frame, HOME, SAVED);
        loadWebsitePreview.mockResolvedValueOnce('<p>Team</p>');
        await preview.show(frame, TEAM, SAVED);
        home.reject(new Error('offline'));
        await first;
        expect(failed).not.toHaveBeenCalled();
        expect(frame.srcdoc).toBe('<p>Team</p>');
    });
});
