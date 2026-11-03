import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner, pageHeader } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { addPasskey, loadMyPasskeys, removeMyPasskey, signOutOthers } from '../control/AuthControl.js';
import { ensureConfirmed } from './ConfirmPasskeyDialog.js';
import { deviceTable } from './DeviceTable.js';
import { passkeyError } from './PasskeyErrors.js';
import { passkeyHelp } from './PasskeyHelp.js';

/**
 * "Meine Anmeldung" for everybody: the own devices, add another one, remove a lost one (never the last), sign out on
 * all other devices.
 */
class AccountPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, devices: [], busy: false, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            const devices = await loadMyPasskeys();
            this._set({ loading: false, devices });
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
        const { loading, devices, busy, message, error } = this.state;
        const onlyOne = devices.length === 1;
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
