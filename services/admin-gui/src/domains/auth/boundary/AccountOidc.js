import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { disconnectMyOidc, loadMyOidc, startOidcConnect } from '../control/AuthControl.js';
import { ensureConfirmed } from './ConfirmPasskeyDialog.js';

/**
 * <cayu-account-oidc>: the card of the login on "Meine Anmeldung" (OIDC, #33) — only where one is set up. Connect (after confirming with the way
 * in that is already there: the browser goes to the provider and comes back connected) or separate (never the last way in, the server says so).
 */
class AccountOidc extends BaseElement {
    constructor() {
        super();
        this.state = { oidc: null, busy: false, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            this._set({ oidc: await loadMyOidc() });
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    async _connect() {
        this._set({ busy: true, message: null, error: null });
        try {
            // first the way in that is already there — a stolen session must not bring its own login
            if (!await ensureConfirmed()) {
                this._set({ busy: false });
                return;
            }
            location.assign(await startOidcConnect());
        } catch (err) {
            this._set({ busy: false, error: errorText(err) });
        }
    }

    async _disconnect() {
        const { name } = this.state.oidc;
        if (!await confirmDialog({ title: get('account.oidc.disconnectTitle', { name }), text: get('account.oidc.disconnectText', { name }),
            confirmLabel: get('account.oidc.disconnect'), danger: true })) {
            return;
        }
        this._set({ busy: true, message: null, error: null });
        try {
            if (!await ensureConfirmed()) {
                this._set({ busy: false });
                return;
            }
            await disconnectMyOidc();
            this._set({ busy: false, message: get('account.oidc.disconnected', { name }) });
            await this._load();
        } catch (err) {
            this._set({ busy: false, error: errorText(err) });
        }
    }

    view() {
        const { oidc, busy, message, error } = this.state;
        if (!oidc?.available && !error) {
            return '';
        }
        const name = oidc?.name ?? '';
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-account-oidc">
                <h2 class="pf-section__title" id="cayu-account-oidc">${get('account.oidc.title', { name })}</h2>
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}
                ${oidc ? html`
                    <p class="pf-hint">${get(oidc.connected ? 'account.oidc.connected' : 'account.oidc.notConnected', { name })}</p>
                    <div class="pf-section__actions">
                        ${oidc.connected ? html`
                            <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._disconnect()}">
                                ${get('account.oidc.disconnect')}
                            </button>` : html`
                            <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" @click="${() => this._connect()}">
                                ${icon('world')} ${get('account.oidc.connect', { name })}
                            </button>`}
                    </div>` : ''}
            </section>`;
    }
}

customElements.define('cayu-account-oidc', AccountOidc);
