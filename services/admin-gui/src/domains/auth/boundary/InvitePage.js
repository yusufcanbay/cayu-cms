import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { loadInvite, registerPasskey } from '../control/AuthControl.js';
import { passkeyError } from './PasskeyErrors.js';

/**
 * Invitation link /admin/invite#<token> (the token is in the fragment, so it never reaches server logs):
 * set up a passkey on this device.
 */
class InvitePage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, invite: null, busy: false, error: null };
        this.token = location.hash.slice(1);
    }

    connectedCallback() {
        super.connectedCallback();
        loadInvite(this.token)
            .then(invite => this._set({ loading: false, invite }))
            .catch(() => this._set({ loading: false, invite: null }));
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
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

    view() {
        const { loading, invite, busy, error } = this.state;
        return html`
            <main class="cayu-auth">
                <div class="pf-card cayu-auth__card">
                    <span class="pf-nav__logo">${icon('world', 24)}</span>
                    ${loading ? html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>`
                    : !invite ? html`
                        <h1 class="pf-page__title">${get('auth.inviteInvalidTitle')}</h1>
                        <p class="pf-page__subtitle">${get('auth.inviteInvalidText')}</p>`
                    : html`
                        <h1 class="pf-page__title">${get('auth.inviteTitle', { name: invite.name })}</h1>
                        <p class="pf-page__subtitle">${get('auth.inviteText')}</p>
                        ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                        <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" @click="${() => this._register()}">
                            ${icon('key')} ${get('auth.createPasskey')}
                        </button>`}
                </div>
            </main>
        `;
    }
}

customElements.define('cayu-invite-page', InvitePage);
