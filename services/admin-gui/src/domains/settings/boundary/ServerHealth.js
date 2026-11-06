import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { loadHealth } from '../control/SettingsControl.js';

const BYTES_PER_MB = 1000 * 1000;
const BYTES_PER_GB = 1000 * BYTES_PER_MB;

/**
 * <cayu-server-health>: what is going on behind the website — the same checks Docker reads on the server (/q/health/ready), for people who have
 * no access to it: the database answers, the folders of the website and of the media can be written to and have room. Each part says in words
 * whether it is fine (not by colour alone) and, if not, what to do; the build of the website says when it was last built.
 */
class ServerHealth extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, checking: false, health: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._check();
    }

    async _check() {
        this._set({ checking: true });
        try {
            const health = await loadHealth();
            this._set({ loading: false, checking: false, health, error: null });
        } catch {
            this._set({ loading: false, checking: false, error: get('errors.generic') });
        }
    }

    /** Free space as people read it: "12.3 GB", "450 MB". */
    _free(bytes) {
        const big = bytes >= BYTES_PER_GB;
        const amount = big ? bytes / BYTES_PER_GB : bytes / BYTES_PER_MB;
        return new Intl.NumberFormat(document.documentElement.lang || 'de', {
            style: 'unit', unit: big ? 'gigabyte' : 'megabyte', maximumFractionDigits: 1,
        }).format(amount);
    }

    /** When the website was last built, as people read it: "6. Nov., 18:12". */
    _time(iso) {
        return new Intl.DateTimeFormat(document.documentElement.lang || 'de', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));
    }

    _part(part) {
        const state = part.up
            ? html`<span class="pf-badge pf-badge--success">${icon('circle-check', 16)} ${get('settings.health.ok')}</span>`
            : html`<span class="pf-badge pf-badge--error">${icon('alert-triangle', 16)} ${get('settings.health.down')}</span>`;
        const free = part.freeBytes != null ? html`<span class="pf-hint">${get('settings.health.free', { free: this._free(part.freeBytes) })}</span>` : '';
        const built = part.builtAt ? html`<span class="pf-hint">${get('settings.health.builtAt', { time: this._time(part.builtAt) })}</span>` : '';
        const problem = part.problem ? html`<span class="pf-hint">${get(`settings.health.problems.${part.problem}`)}</span>` : '';
        return html`
            <li class="cayu-server-health__part">
                <span class="cayu-server-health__name">${get(`settings.health.parts.${part.name}`)}</span>
                ${state} ${free} ${built} ${problem}
            </li>`;
    }

    view() {
        const { loading, checking, health, error } = this.state;
        const title = html`<h2 class="pf-section__title" id="cayu-settings-health">${get('settings.health.title')}</h2>`;
        if (loading) {
            return html`<section class="pf-card pf-section" aria-labelledby="cayu-settings-health" aria-busy="true">${title}</section>`;
        }
        const summary = health && (health.up
            ? html`<p class="pf-banner pf-banner--success" role="status">${get('settings.health.allGood')}</p>`
            : html`<p class="pf-banner pf-banner--error" role="status">${get('settings.health.someDown')}</p>`);
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-health">
                ${title}
                <p class="pf-hint">${get('settings.health.intro')}</p>
                ${errorBanner(error)}
                ${summary ?? ''}
                ${health ? html`<ul class="cayu-server-health__parts">${health.parts.map(part => this._part(part))}</ul>` : ''}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${checking}" @click="${() => this._check()}">
                        ${icon('refresh')} ${get(checking ? 'settings.health.checking' : 'settings.health.check')}</button>
                </div>
            </section>`;
    }
}

customElements.define('cayu-server-health', ServerHealth);
