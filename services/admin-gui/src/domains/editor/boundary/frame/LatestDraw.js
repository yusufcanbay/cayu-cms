/**
 * The preview is drawn anew after many changes, each time loaded from the server first — so an older one may be loaded after a newer one. Only the
 * newest is shown; whoever waits for an older one waits for the newest instead (the preview is then the one to go on with).
 */
export class LatestDraw {
    constructor() {
        this._turn = 0;
        this._newest = Promise.resolve();
    }

    /** draw(isLatest): loads and shows; asks isLatest after each wait and stops when it says no. Resolves once the newest is shown. */
    start(draw) {
        this._turn += 1;
        const turn = this._turn;
        const isLatest = () => turn === this._turn;
        this._newest = draw(isLatest).then(() => (isLatest() ? undefined : this._newest));
        return this._newest;
    }

    /** Nothing is shown any more (the editor is left). */
    stop() {
        this._turn += 1;
        this._newest = Promise.resolve();
    }
}
