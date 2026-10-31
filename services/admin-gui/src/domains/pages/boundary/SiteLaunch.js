import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { icon } from '../../../shared/icons.js';
import { launchSite, loadLaunch } from '../control/PageControl.js';
import { errorBanner } from '../../../shared/components/PageParts.js';

/**
 * <cayu-site-launch>: a website from a template is not online until its legal notice and privacy policy are filled in.
 * Shows them — done or still to fill in, each a link to its page — and "Put the website online" once both are done and
 * the person confirmed that they are only examples and their own responsibility. Fires "launched".
 */
class SiteLaunch extends BaseElement {
    constructor() {
        super();
        this.state = { status: null, busy: false, error: null, confirmed: false };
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
            const result = await launchSite(this.state.confirmed);
            this._set({ busy: false, status: null });
            this.dispatchEvent(new CustomEvent('launched', { detail: result, bubbles: true }));
        } catch (err) {
            const code = errorCode(err);
            this._set({ busy: false, error: get(code ? `errors.${code}` : 'errors.generic') });
        }
    }

    view() {
        const { status, busy, error, confirmed } = this.state;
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
                <label class="pf-checkbox">
                    <input class="pf-checkbox__input" type="checkbox" .checked="${confirmed}"
                        aria-describedby="cayu-launch-disclaimer" @change="${(e) => this._set({ confirmed: e.target.checked })}">
                    <span class="pf-checkbox__box" aria-hidden="true"></span>
                    <span class="pf-checkbox__label">${get('siteLaunch.confirm')}</span>
                </label>
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy || !status.ready || !confirmed}"
                        aria-describedby="${status.ready ? nothing : 'cayu-launch-title'}" @click="${() => this._launch()}">
                        ${get(busy ? 'siteLaunch.launching' : 'siteLaunch.launch')}</button>
                </div>
            </section>`;
    }
}

customElements.define('cayu-site-launch', SiteLaunch);
