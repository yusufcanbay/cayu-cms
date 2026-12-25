import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { isServerTrouble } from '../../../shared/services/Action.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { loadInvite, loadTotp, oidcConnectAddress, registerPasskey, registerPassword } from '../control/AuthControl.js';
import { passkeyError } from './PasskeyErrors.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { passkeyHelp } from './PasskeyHelp.js';
import { passwordSetupForm } from './PasswordSetupForm.js';
import { recoveryCodesView } from './RecoveryCodes.js';
import { unreachableText } from './Unreachable.js';
import { passwordOffered } from '../../../shared/session.js';

/** What the page shows: the choice, the password form, the recovery codes after setting up. */
const MODE = { CHOOSE: 'choose', PASSWORD: 'password', CODES: 'codes' };

/**
 * Invitation link /admin/invite#<token> (the token is in the fragment, so it never reaches server logs): set up a passkey on this device —
 * or, where that does not work (Linux, no phone), password + a code from an authenticator app — or, where one is set up, connect with the login of
 * the provider (OIDC, #33; not for the owner, who keeps a passkey).
 */
class InvitePage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, unreachable: false, invite: null, busy: false, error: null, mode: MODE.CHOOSE, totp: null, codes: [] };
        this.token = location.hash.slice(1);
    }

    connectedCallback() {
        super.connectedCallback();
        loadInvite(this.token)
            .then(invite => this._set({ loading: false, invite }))
            .catch((err) => this._set({ loading: false, invite: null, unreachable: isServerTrouble(err) }));
    }

    async _register() {
        this._set({ busy: true, error: null });
        try {
            await registerPasskey(this.token, this.state.invite);
            location.assign('/admin/pages');
        } catch (err) {
            this._set({ busy: false, error: passkeyError(err) });
        }
    }

    async _choosePassword() {
        this._set({ mode: MODE.PASSWORD, error: null });
        if (this.state.totp) {
            return;
        }
        try {
            const totp = await loadTotp(this.token);
            this._set({ totp });
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    async _registerPassword({ loginName, password, repeated, code }) {
        if (password !== repeated) {
            this._set({ error: get('password.mismatch') });
            return;
        }
        this._set({ busy: true, error: null });
        try {
            const codes = await registerPassword(this.token, { loginName, password, secret: this.state.totp.secret, code });
            this._set({ busy: false, mode: MODE.CODES, codes });
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'auth.failed') });
        }
    }

    _invitation() {
        const { invite, unreachable } = this.state;
        if (unreachable) {
            return unreachableText();
        }
        if (!invite) {
            return html`
                <h1 class="pf-page__title">${get('auth.inviteInvalidTitle')}</h1>
                <p class="pf-page__subtitle">${get('auth.inviteInvalidText')}</p>`;
        }
        return this._content();
    }

    _content() {
        const { invite, busy, error, mode, totp, codes } = this.state;
        switch (mode) {
            case MODE.PASSWORD:
                return html`
                    <h1 class="pf-page__title">${get('password.setupTitle')}</h1>
                    <p class="pf-page__subtitle">${get('password.setupText')}</p>
                    ${errorBanner(error)}
                    ${passwordSetupForm({ totp, busy, onSubmit: (data) => this._registerPassword(data),
                        onBack: () => this._set({ mode: MODE.CHOOSE, error: null }) })}`;
            case MODE.CODES:
                return html`
                    <h1 class="pf-page__title">${get('password.codesTitle')}</h1>
                    ${recoveryCodesView(codes)}
                    <button type="button" class="pf-btn pf-btn--filled" @click="${() => location.assign('/admin/pages')}">
                        ${get('password.continue')}
                    </button>`;
            case MODE.CHOOSE:
                return html`
                    <h1 class="pf-page__title">${get('auth.inviteTitle', { name: invite.name })}</h1>
                    <p class="pf-page__subtitle">${get('auth.inviteText')}</p>
                    ${errorBanner(error)}
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" @click="${() => this._register()}">
                        ${icon('key')} ${get('auth.createPasskey')}
                    </button>
                    ${passkeyHelp()}
                    ${invite.oidc ? html`
                        <p class="pf-hint">${get('auth.oidcInstead', { name: invite.oidc })}</p>
                        <a class="pf-btn pf-btn--outlined" href="${oidcConnectAddress(this.token)}">
                            ${icon('world')} ${get('auth.oidcConnect', { name: invite.oidc })}
                        </a>` : ''}
                    ${passwordOffered() ? html`
                        <p class="pf-hint">${get('password.instead')}</p>
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._choosePassword()}">
                            ${icon('lock')} ${get('password.choose')}
                        </button>` : ''}`;
        }
        return '';
    }

    view() {
        const { loading } = this.state;
        return html`
            <main class="cayu-auth">
                <div class="pf-card cayu-auth__card">
                    <span class="pf-nav__logo">${icon('world', 24)}</span>
                    ${loading ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>` : this._invitation()}
                </div>
            </main>
        `;
    }
}

customElements.define('cayu-invite-page', InvitePage);
