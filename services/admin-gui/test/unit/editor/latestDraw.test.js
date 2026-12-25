import { describe, expect, it } from 'vitest';
import { LatestDraw } from '../../../src/domains/editor/boundary/frame/LatestDraw.js';

/** A step that is done when the test says so. */
function step() {
    const waiting = {};
    waiting.promise = new Promise((resolve) => { waiting.done = resolve; });
    return waiting;
}

describe('LatestDraw', () => {
    it('onlyTheLastOneIsShownAndTheOthersWaitForIt', async () => {
        const draws = new LatestDraw();
        const [german, english] = [step(), step()];
        const shown = [];
        const draw = (view, loaded) => draws.start(async (isLatest) => {
            await loaded.promise;
            if (isLatest()) {
                shown.push(view);
            }
        });
        let firstDone = false;
        const first = draw('de', german).then(() => { firstDone = true; });
        const second = draw('en', english);

        // the older one is loaded first: not shown, and whoever waits for it waits for the newer one
        german.done();
        await new Promise(resolve => { setTimeout(resolve); });
        expect(shown).toEqual([]);
        expect(firstDone).toBe(false);

        english.done();
        await Promise.all([first, second]);
        expect(shown).toEqual(['en']);
    });

    it('anOlderOneLoadedLastDoesNotReplaceTheNewerOne', async () => {
        const draws = new LatestDraw();
        const [german, english] = [step(), step()];
        const shown = [];
        const all = [['de', german], ['en', english]].map(([view, loaded]) => draws.start(async (isLatest) => {
            await loaded.promise;
            if (isLatest()) {
                shown.push(view);
            }
        }));
        english.done();
        await all[1];
        german.done();
        await all[0];
        expect(shown).toEqual(['en']);
    });

    it('nothingIsShownOnceStopped', async () => {
        const draws = new LatestDraw();
        const loaded = step();
        let latest = null;
        const drawing = draws.start(async (isLatest) => {
            await loaded.promise;
            latest = isLatest();
        });
        draws.stop();
        loaded.done();
        await drawing;
        expect(latest).toBe(false);
    });
});
