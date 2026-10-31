import { html } from '../../../libs/lit-html.js';
import { get, listenForLangChanged } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import MenuButton from '../../../shared/components/MenuButton.js';
import { me } from '../../../shared/session.js';
import { logout } from '../control/AuthControl.js';

/**
 * Name of the signed-in person in the top bar, with "sign out".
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

    async _logout() {
        await logout();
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
                            <button class="pf-menu__item" role="menuitem" @click="${() => this._logout()}">
                                ${icon('logout', 18)} <span>${get('auth.signOut')}</span>
                            </button>
                        </li>
                    </ul>` : ''}
            </div>
        `;
    }
}

customElements.define('cayu-user-menu', UserMenu);
