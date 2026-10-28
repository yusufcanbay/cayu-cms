import { html, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';

/** The admin's script — a new version of CaYu comes with a new one. */
const SCRIPT = '/admin/app.js';
const CHECK_EVERY = 60_000;

/**
 * <cayu-update-notice>: notices when CaYu was updated on the server while the admin is open (the open tab still runs
 * the old version — new things would not work) and offers to reload. Checks once a minute and when the tab is looked at
 * again. Before reloading, open pages save what is not saved yet (event "cayu-before-reload", detail.wait(promise)).
 */
class UpdateNotice extends HTMLElement {
    constructor() {
        super();
        this._known = null;
        this._updated = false;
        this._onVisible = () => {
            if (document.visibilityState === 'visible') {
                this._check();
            }
        };
    }

    connectedCallback() {
        this.setAttribute('role', 'status');
        this._check();
        this._interval = setInterval(() => this._check(), CHECK_EVERY);
        document.addEventListener('visibilitychange', this._onVisible);
    }

    disconnectedCallback() {
        clearInterval(this._interval);
        document.removeEventListener('visibilitychange', this._onVisible);
    }

    async _check() {
        if (this._updated) {
            return;
        }
        let stamp = null;
        try {
            const response = await fetch(SCRIPT, { method: 'HEAD', cache: 'no-store' });
            stamp = response.ok ? (response.headers.get('etag') ?? response.headers.get('last-modified')) : null;
        } catch {
            // offline or restarting: next time
        }
        if (!stamp) {
            return;
        }
        if (this._known === null) {
            this._known = stamp;
        } else if (stamp !== this._known) {
            this._updated = true;
            clearInterval(this._interval);
            this._draw();
        }
    }

    async _reload() {
        const waiting = [];
        window.dispatchEvent(new CustomEvent('cayu-before-reload', { detail: { wait: (promise) => waiting.push(promise) } }));
        await Promise.allSettled(waiting);
        location.reload();
    }

    _draw() {
        render(this._updated ? html`
            <div class="pf-banner pf-banner--info pf-banner--action cayu-update-notice">
                <span class="pf-banner__text">${get('common.updated')}</span>
                <button type="button" class="pf-btn pf-btn--filled" @click="${() => this._reload()}">${get('common.reload')}</button>
            </div>` : '', this);
    }
}

customElements.define('cayu-update-notice', UpdateNotice);
