import { get } from '../../App.js';
import { confirmDialog } from './ConfirmDialog.js';

/**
 * Asks before a page with changes not saved is left — one for every page saved with a button (own CSS, menu, form
 * builder) and for the editor when saving on its own failed. The page starts it in connectedCallback, stops it in disconnectedCallback and hands its onBeforeLeave on.
 * isUnsaved: whether something would be lost right now (read from the store, not from what was drawn last).
 */
export class UnsavedGuard {
    constructor(isUnsaved) {
        this.isUnsaved = isUnsaved;
        this._onBeforeUnload = (event) => {
            if (this.isUnsaved()) {
                event.preventDefault();
            }
        };
    }

    /** The tab closed or loaded anew: the browser asks, in its own words. */
    start() {
        window.addEventListener('beforeunload', this._onBeforeUnload);
    }

    stop() {
        window.removeEventListener('beforeunload', this._onBeforeUnload);
    }

    /** Vaadin Router (onBeforeLeave): another page of the admin — only after a yes. */
    async beforeLeave(commands) {
        if (!this.isUnsaved()) {
            return undefined;
        }
        const leave = await confirmDialog({ title: get('common.leaveTitle'), text: get('common.leaveText'), confirmLabel: get('common.leave') });
        return leave ? undefined : commands.prevent();
    }
}
