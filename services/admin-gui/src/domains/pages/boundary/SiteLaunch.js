import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import store from '../../../store/Store.js';
import { launchWebsite, openLaunch } from '../control/SiteTemplateRequests.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { quoted } from '../../../shared/utils/quoted.js';

/**
 * <cayu-site-launch>: a website from a template is not online yet. "Put the website online" publishes every complete
 * page at once; above it a reminder of the legal notice and privacy policy of the template — done or still to fill in,
 * each a link to its page. They are examples, the people of the website decide on them: nothing waits for them,
 * but with one still to fill in the button asks first.
 */
class SiteLaunch extends BaseElement {
    extractState(state) {
        return state.siteLaunch;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openLaunch());
    }

    /** Online at once, or — with a legal page still to fill in, which stays offline — only after the question. */
    async _launch() {
        const open = this.state.status.legal.filter(page => !page.complete).map(page => quoted(page.title, get));
        const confirmed = !open.length || await confirmDialog({
            title: get('siteLaunch.openTitle'),
            text: get('siteLaunch.openText', { pages: open.join(', ') }),
            confirmLabel: get('siteLaunch.openConfirm'),
        });
        if (confirmed) {
            store.dispatch(launchWebsite());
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
                ${errorBanner(infoText(error))}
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
