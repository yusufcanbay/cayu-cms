import { html, render } from './libs/lit-html.js';
import './domains/layout/Sidebar.js';
import './shared/components/LangSelect.js';
import { CayuRouter } from './router/CayuRouter.js';

class AdminRoot extends HTMLElement {
    connectedCallback() {
        render(html`
            <div class="pf-layout">
                <cayu-sidebar></cayu-sidebar>
                <div class="pf-main">
                    <header class="pf-topbar">
                        <div class="pf-topbar__actions">
                            <cayu-lang-select></cayu-lang-select>
                        </div>
                    </header>
                    <main id="outlet"></main>
                </div>
            </div>
        `, this);

        new CayuRouter(this.querySelector('#outlet'));
    }
}

customElements.define('cayu-admin-root', AdminRoot);
