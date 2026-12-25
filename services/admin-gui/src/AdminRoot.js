import { html, render } from './libs/lit-html.js';
import './domains/layout/Sidebar.js';
import './shared/components/LangSelect.js';
import './shared/components/Notice.js';
import './shared/components/Field/fields.js';
import './shared/components/UpdateNotice.js';
import './domains/auth/boundary/LoginPage.js';
import './domains/auth/boundary/InvitePage.js';
import './domains/auth/boundary/UserMenu.js';
import { unreachableText } from './domains/auth/boundary/Unreachable.js';
import { CayuRouter } from './router/CayuRouter.js';
import { loadArea, loadMe, loadStatus } from './domains/auth/control/AuthControl.js';
import { productName, setArea, setMe, setStatus } from './shared/session.js';
import { isServerTrouble, setConfirmHandler } from './shared/services/Action.js';
import { confirmPasskey } from './domains/auth/boundary/ConfirmPasskeyDialog.js';
import { RETURN_KEY, returnAfterConfirm } from './domains/auth/entity/OidcReturn.js';
import { get } from './App.js';
import './domains/pages/boundary/SiteVersion.js';

/**
 * Starts the admin: invitation links work without sign-in; otherwise the person must be signed in (passkey) —
 * if not, the login (or, on a fresh installation, the setup) is shown instead of the admin. When the server does not answer, that is said.
 */
class AdminRoot extends HTMLElement {
    async connectedCallback() {
        // the name of the admin (also in the tab) and what else the server says before sign-in (the invitation page too: password + code offered?)
        const status = await loadStatus().catch(() => ({ setupRequired: false }));
        setStatus(status);
        document.title = productName();
        if (location.pathname.startsWith('/admin/invite')) {
            render(html`<cayu-invite-page></cayu-invite-page>`, this);
            return;
        }
        try {
            setMe(await loadMe());
            // without it the admin shows everything; the server still refuses what is outside the area
            setArea(await loadArea().catch(() => null));
        } catch (err) {
            if (isServerTrouble(err)) {
                render(html`<main class="cayu-auth"><div class="pf-card cayu-auth__card">${unreachableText()}</div></main>`, this);
                return;
            }
            render(html`<cayu-login-page .setupRequired="${status.setupRequired}"></cayu-login-page>`, this);
            return;
        }
        // protected actions (people, devices, export …) ask for the passkey once more, then go on
        setConfirmHandler(confirmPasskey);
        // back from confirming at the provider: to the place it left, saying whether it worked
        const back = returnAfterConfirm(location.search, sessionStorage.getItem(RETURN_KEY));
        sessionStorage.removeItem(RETURN_KEY);
        if (back) {
            history.replaceState(null, '', back.path);
        }
        // A session that ends while working (expired, person removed) leads back to the login
        window.addEventListener('cayu-unauthorized', () => location.reload(), { once: true });
        render(html`
            <div class="pf-layout">
                <cayu-sidebar></cayu-sidebar>
                <div class="pf-main">
                    <header class="pf-topbar">
                        <div class="pf-topbar__actions">
                            <cayu-lang-select></cayu-lang-select>
                            <cayu-user-menu></cayu-user-menu>
                        </div>
                    </header>
                    <cayu-site-version-banner></cayu-site-version-banner>
                    <cayu-notice .message="${back ? get(back.message) : null}"></cayu-notice>
                    <main id="outlet"></main>
                </div>
                <cayu-update-notice></cayu-update-notice>
            </div>
        `, this);

        new CayuRouter(this.querySelector('#outlet'));
    }
}

customElements.define('cayu-admin-root', AdminRoot);
