import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { launchSite, loadLaunch } from '../control/PageControl.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';

/**
 * <cayu-site-launch>: a website from a template is not online yet. "Put the website online" publishes every complete
 * page at once; above it a reminder of the legal notice and privacy policy of the template — done or still to fill in,
 * each a link to its page. They are examples, the people of the website decide on them: nothing waits for them.
 * Fires "launched".
 */
class SiteLaunch extends BaseElement {
    constructor() {
        super();
        this.state = { status: null, busy: false, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this.refresh();
    }

    /** Loads the state again (after a template was applied). */
    async refresh() {
        try {
            this._set({ status: await loadLaunch() });
        } catch {
            this._set({ status: null });
        }
    }

    async _launch() {
        this._set({ busy: true, error: null });
        try {
            const result = await launchSite();
            this._set({ busy: false, status: null });
            this.dispatchEvent(new CustomEvent('launched', { detail: result, bubbles: true }));
        } catch (err) {
            this._set({ busy: false, error: errorText(err) });
        }
    }

    view() {
        const { status, busy, error } = this.state;
        if (!status?.pending) {
            return nothing;
        }
        return html`
            <section class="pf-card pf-section cayu-site-launch" aria-labelledby="cayu-launch-title">
                <h2 class="pf-section__title" id="cayu-launch-title">${get('siteLaunch.title')}</h2>
                <p class="pf-hint">${get('siteLaunch.hint')}</p>
                ${errorBanner(error)}
                <ul class="cayu-site-launch__list" role="list">
                    ${status.legal.map(page => html`
                        <li class="cayu-site-launch__item ${page.complete ? 'cayu-site-launch__item--done' : ''}">
                            ${icon(page.complete ? 'circle-check' : 'alert-triangle', 20)}
                            <a href="/admin/pages/${page.id}">${page.title}</a>
                            <span class="cayu-site-launch__state">${get(page.complete ? 'siteLaunch.done' : 'siteLaunch.toFill')}</span>
                        </li>`)}
                </ul>
                <div class="pf-banner pf-banner--warning" id="cayu-launch-disclaimer">${get('siteLaunch.disclaimer')}</div>
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" aria-describedby="cayu-launch-disclaimer"
                        @click="${() => this._launch()}">
                        ${get(busy ? 'siteLaunch.launching' : 'siteLaunch.launch')}</button>
                </div>
            </section>`;
    }
}

customElements.define('cayu-site-launch', SiteLaunch);
