import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { addPasskey, loadAccountTotp, loadMyPasskeys, loadSignInWays, newRecoveryCodes, removeMyPassword, removeMyPasskey, setUpMyPassword, signOutOthers }
    from '../control/AuthControl.js';
import { accountPasswordSection } from './AccountPassword.js';
import './AccountOidc.js';
import { ensureConfirmed } from './ConfirmPasskeyDialog.js';
import { deviceTable } from './DeviceTable.js';
import { passkeyError } from './PasskeyErrors.js';
import { passkeyHelp } from './PasskeyHelp.js';

/**
 * "Meine Anmeldung" for everybody: the own devices, add another one, remove a lost one (never the last way in), password + code with new
 * recovery codes, the login of the provider (OIDC, where one is set up), sign out on all other devices.
 */
class AccountPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, devices: [], ways: null, codes: null, busy: false, message: null, error: null, setup: false, totp: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            const [devices, ways] = await Promise.all([loadMyPasskeys(), loadSignInWays()]);
            this._set({ loading: false, devices, ways });
        } catch (err) {
            this._set({ loading: false, error: errorText(err) });
        }
    }

    async _add() {
        this._set({ busy: true, message: null, error: null });
        try {
            // first the passkey that is already there — a stolen session must not bring its own device
            if (!await ensureConfirmed()) {
                this._set({ busy: false });
                return;
            }
            await addPasskey();
            this._set({ busy: false, message: get('account.added') });
            await this._load();
        } catch (err) {
            this._set({ busy: false, error: passkeyError(err) });
        }
    }

    async _remove(device) {
        if (!await confirmDialog({ title: get('account.removeTitle'), text: get('account.removeText'),
            confirmLabel: get('account.remove'), danger: true })) {
            return;
        }
        try {
            await removeMyPasskey(device.id);
            this._set({ message: get('account.removed'), error: null });
            await this._load();
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    async _newCodes() {
        if (!await confirmDialog({ title: get('password.newCodesTitle'), text: get('password.newCodesText'),
            confirmLabel: get('password.newCodes') })) {
            return;
        }
        this._set({ busy: true, message: null, error: null });
        try {
            if (!await ensureConfirmed()) {
                this._set({ busy: false });
                return;
            }
            const codes = await newRecoveryCodes();
            this._set({ busy: false, codes });
            await this._load();
        } catch (err) {
            this._set({ busy: false, error: errorText(err) });
        }
    }

    /** The form for password + code: a new secret for the app each time it opens. */
    async _openPassword() {
        this._set({ setup: true, totp: null, codes: null, message: null, error: null });
        try {
            this._set({ totp: await loadAccountTotp() });
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    async _setUpPassword({ loginName, password, repeated, code }) {
        if (password !== repeated) {
            this._set({ error: get('password.mismatch') });
            return;
        }
        this._set({ busy: true, message: null, error: null });
        try {
            // first the way in that is already there — a stolen session must not set its own password
            if (!await ensureConfirmed()) {
                this._set({ busy: false });
                return;
            }
            const codes = await setUpMyPassword({ loginName, password, secret: this.state.totp.secret, code });
            this._set({ busy: false, setup: false, totp: null, codes, message: get('password.saved') });
            await this._load();
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'auth.failed') });
        }
    }

    async _removePassword() {
        if (!await confirmDialog({ title: get('password.removeTitle'), text: get('password.removeText'),
            confirmLabel: get('password.remove'), danger: true })) {
            return;
        }
        this._set({ busy: true, message: null, error: null });
        try {
            if (!await ensureConfirmed()) {
                this._set({ busy: false });
                return;
            }
            await removeMyPassword();
            this._set({ busy: false, codes: null, message: get('password.removed') });
            await this._load();
        } catch (err) {
            this._set({ busy: false, error: errorText(err) });
        }
    }

    _passwordSection() {
        const { ways, codes, busy, setup, totp } = this.state;
        return accountPasswordSection({ ways, codes, busy, setup, totp,
            onOpen: () => this._openPassword(), onClose: () => this._set({ setup: false, totp: null }),
            onSubmit: (data) => this._setUpPassword(data), onRemove: () => this._removePassword(), onNewCodes: () => this._newCodes() });
    }

    async _signOutOthers() {
        if (!await confirmDialog({ title: get('account.signOutOthersTitle'), text: get('account.signOutOthersText'),
            confirmLabel: get('account.signOutOthersButton') })) {
            return;
        }
        try {
            await signOutOthers();
            this._set({ message: get('account.signedOutOthers'), error: null });
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    view() {
        const { loading, devices, ways, busy, message, error } = this.state;
        const password = ways?.password === true;
        // with password + code, the last passkey may go too: there is still a way in
        const onlyOne = devices.length === 1 && !password;
        return html`
            <div class="pf-page pf-page--narrow">
                ${pageHeader(get('account.title'), get('account.subtitle'))}
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}

                <section class="pf-card pf-table-card" aria-labelledby="cayu-account-devices">
                    ${loading ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>`
                        : deviceTable(devices, 'cayu-account-devices', get('account.devices'), onlyOne ? null : (device) => this._remove(device))}
                </section>
                ${onlyOne ? html`<p class="pf-hint">${get('account.lastHint')}</p>` : ''}
                ${ways ? this._passwordSection() : ''}
                <cayu-account-oidc></cayu-account-oidc>

                <section class="pf-card pf-section" aria-labelledby="cayu-account-add">
                    <h2 class="pf-section__title" id="cayu-account-add">${get('account.add')}</h2>
                    ${onlyOne ? html`<p class="pf-banner pf-banner--info">${get('account.oneDevice')}</p>` : ''}
                    <p class="pf-hint">${get('account.addText')}</p>
                    ${passkeyHelp()}
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" @click="${() => this._add()}">
                            ${icon('key')} ${get('account.addButton')}
                        </button>
                    </div>
                </section>

                <section class="pf-card pf-section" aria-labelledby="cayu-account-sessions">
                    <h2 class="pf-section__title" id="cayu-account-sessions">${get('account.sessions')}</h2>
                    <p class="pf-hint">${get('account.sessionsText')}</p>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._signOutOthers()}">
                            ${icon('logout')} ${get('account.signOutOthersButton')}
                        </button>
                    </div>
                </section>
            </div>
        `;
    }
}

customElements.define('cayu-account-page', AccountPage);
