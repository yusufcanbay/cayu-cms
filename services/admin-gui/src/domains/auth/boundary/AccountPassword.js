import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { recoveryCodesView } from './RecoveryCodes.js';
import { passwordSetupForm } from './PasswordSetupForm.js';
import { passwordOffered } from '../../../shared/session.js';

/** Fewer recovery codes than this left: a warning to make new ones before they run out. */
const FEW_CODES = 3;

/**
 * "Passwort und Code" in "Meine Anmeldung" (ticket #4): set up later, changed (new password or new phone) or removed — removed only while a
 * passkey is left. {@code setup} = the form is open, with the app secret once loaded ({@code totp}).
 */
export function accountPasswordSection({ ways, codes, busy, setup, totp, onOpen, onClose, onSubmit, onRemove, onNewCodes }) {
    const form = setup ? passwordSetupForm({ totp, busy, onSubmit, onBack: onClose }) : '';
    const offered = passwordOffered();
    if (!ways.password && !offered) {
        // only passkeys: nothing to set up
        return '';
    }
    if (!ways.password) {
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-account-password">
                <h2 class="pf-section__title" id="cayu-account-password">${get('password.setupTitle')}</h2>
                <p class="pf-hint">${get('password.addText')}</p>
                ${codes ? recoveryCodesView(codes) : ''}
                ${setup ? form : html`
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${onOpen}">
                            ${icon('lock')} ${get('password.choose')}
                        </button>
                    </div>`}
            </section>`;
    }
    // without a passkey, password + code is the only way in — it stays
    const removable = ways.passkeys > 0;
    return html`
        <section class="pf-card pf-section" aria-labelledby="cayu-account-password">
            <h2 class="pf-section__title" id="cayu-account-password">${get('password.sectionTitle')}</h2>
            <p class="pf-hint">${get('password.sectionText', { loginName: ways.loginName, count: ways.recoveryCodes })}</p>
            ${ways.recoveryCodes < FEW_CODES ? html`<p class="pf-banner pf-banner--warning">${get('password.fewCodes')}</p>` : ''}
            ${codes ? recoveryCodesView(codes) : ''}
            ${offered ? '' : html`<p class="pf-banner pf-banner--info">${get('password.passkeyOnlyNow')}</p>`}
            ${setup ? html`<p class="pf-hint">${get('password.changeText')}</p>${form}` : html`
                ${offered ? html`<p class="pf-hint">${get('password.changeHint')}</p>` : ''}
                <div class="pf-section__actions">
                    ${offered ? html`
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${onOpen}">
                            ${icon('pencil')} ${get('password.change')}
                        </button>
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${onNewCodes}">
                            ${icon('refresh')} ${get('password.newCodes')}
                        </button>` : ''}
                    ${removable ? html`
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}" @click="${onRemove}">
                            ${icon('trash')} ${get('password.remove')}
                        </button>` : ''}
                </div>
                ${removable ? '' : html`<p class="pf-hint">${get('password.lastHint')}</p>`}`}
        </section>`;
}
