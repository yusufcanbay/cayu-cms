import { html } from '../../../libs/lit-html.js';
import { get, listenForLangChanged } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import MenuButton from '../../../shared/components/MenuButton.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { me } from '../../../shared/session.js';
import { Router } from '../../../libs/vaadin-router.js';
import { logout } from '../control/AuthControl.js';

/**
 * Name of the signed-in person in the top bar, with "my sign-in" (own devices) and "sign out".
 */
class UserMenu extends MenuButton {
    connectedCallback() {
        this._removeLangListener = listenForLangChanged(() => this.update());
        super.connectedCallback();
    }

    disconnectedCallback() {
        this._removeLangListener?.();
        super.disconnectedCallback();
    }

    /** Opened again without the error of the last time. */
    toggle(event) {
        this._error = null;
        super.toggle(event);
    }

    _account() {
        this.close();
        Router.go('/admin/account');
    }

    async _logout() {
        this._error = null;
        try {
            await logout();
        } catch (err) {
            // still signed in: said in the menu, which stays open
            this._error = errorText(err, 'auth.signOutFailed');
            this.update();
            return;
        }
        location.assign('/admin/');
    }

    view(open) {
        const person = me();
        return html`
            <div class="pf-menu-anchor">
                <button class="pf-menu-trigger" aria-haspopup="menu" aria-expanded="${open}" @click="${(event) => this.toggle(event)}">
                    ${icon('user-plus', 18)}
                    <span>${person?.name ?? ''}</span>
                    ${icon('chevron-down', 16)}
                </button>
                ${open ? html`
                    <ul class="pf-menu" role="menu">
                        <li role="none">
                            <button class="pf-menu__item" role="menuitem" @click="${() => this._account()}">
                                ${icon('key', 18)} <span>${get('auth.account')}</span>
                            </button>
                        </li>
                        <li role="none">
                            <button class="pf-menu__item" role="menuitem" @click="${() => this._logout()}">
                                ${icon('logout', 18)} <span>${get('auth.signOut')}</span>
                            </button>
                        </li>
                        ${this._error ? html`<li role="none">${errorBanner(this._error)}</li>` : ''}
                    </ul>` : ''}
            </div>
        `;
    }
}

customElements.define('cayu-user-menu', UserMenu);
