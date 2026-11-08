import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { ensureConfirmed } from '../../auth/boundary/ConfirmPasskeyDialog.js';
import { isAdmin } from '../../../shared/session.js';
import { loadSiteVersion, putSiteVersionBack, putSiteVersionOnline, startSiteVersion } from '../control/PageControl.js';

/** After a change of version the whole admin shows another website: start again from its home. */
const reloadAdmin = () => location.assign('/admin/');

/**
 * <cayu-site-version-banner>: while a new version of the website is worked on, says so on every page of the admin — outside, the people still see
 * the website online — and offers both ways out: put the new version online, or put it aside (kept as an own template) and go back.
 */
class SiteVersionBanner extends BaseElement {
    constructor() {
        super();
        this.state = { version: null, busy: false, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        loadSiteVersion().then(version => this._set({ version })).catch(() => this._set({ version: null }));
    }

    async _online() {
        if (!await confirmDialog({ title: get('siteVersion.onlineTitle'), text: get('siteVersion.onlineText'), confirmLabel: get('siteVersion.online') })) {
            return;
        }
        await this._run(() => putSiteVersionOnline());
    }

    async _back() {
        const name = get('siteVersion.keptName', { date: formatDateTime(new Date().toISOString()) });
        if (!await confirmDialog({ title: get('siteVersion.backTitle'), text: get('siteVersion.backText', { name }), confirmLabel: get('siteVersion.back'),
            danger: true })) {
            return;
        }
        await this._run(() => putSiteVersionBack(name));
    }

    /** Both replace a whole website: the passkey once more, then the admin starts again. */
    async _run(action) {
        if (!await ensureConfirmed()) {
            return;
        }
        this._set({ busy: true, error: null });
        try {
            await action();
            reloadAdmin();
        } catch (err) {
            this._set({ busy: false, error: errorText(err) });
        }
    }

    view() {
        const { version, busy, error } = this.state;
        if (!version?.started) {
            return '';
        }
        return html`
            <div class="pf-banner pf-banner--info pf-banner--action cayu-site-version" role="region" aria-label="${get('siteVersion.label')}">
                <span class="pf-banner__text">${get('siteVersion.working', { since: formatDateTime(version.since) })}</span>
                ${isAdmin() ? html`<span class="cayu-site-version__actions">
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" @click="${() => this._online()}">
                        ${icon('upload')} ${get('siteVersion.online')}</button>
                    <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._back()}">${get('siteVersion.back')}</button>
                </span>` : ''}
            </div>
            ${errorBanner(error)}`;
    }
}

/**
 * <cayu-site-version-start>: try something else without the people noticing — a new version starts empty (a template or blank, as for a new website)
 * while the website online stays as it is outside, with its forms.
 */
class SiteVersionStart extends BaseElement {
    constructor() {
        super();
        this.state = { version: null, busy: false, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        loadSiteVersion().then(version => this._set({ version })).catch(() => this._set({ version: null }));
    }

    async _start() {
        if (!await confirmDialog({ title: get('siteVersion.startTitle'), text: get('siteVersion.startText'), confirmLabel: get('siteVersion.start') })) {
            return;
        }
        this._set({ busy: true, error: null });
        try {
            await startSiteVersion();
            reloadAdmin();
        } catch (err) {
            this._set({ busy: false, error: errorText(err) });
        }
    }

    view() {
        const { version, busy, error } = this.state;
        if (!version || version.started) {
            return '';
        }
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-site-version-start">
                <h2 class="pf-section__title" id="cayu-site-version-start">${get('siteVersion.startTitle')}</h2>
                <p class="pf-hint">${get('siteVersion.startHint')}</p>
                ${errorBanner(error)}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._start()}">
                        ${icon('copy')} ${get('siteVersion.start')}</button>
                </div>
            </section>`;
    }
}

customElements.define('cayu-site-version-banner', SiteVersionBanner);
customElements.define('cayu-site-version-start', SiteVersionStart);
