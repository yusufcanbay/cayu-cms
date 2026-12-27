import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { confirmWithCode, confirmWithPasskey, loadConfirmed, loadMyOidc, loadSignInWays, startOidcConfirm } from '../control/AuthControl.js';
import { RETURN_KEY } from '../entity/OidcReturn.js';
import { passkeyError } from './PasskeyErrors.js';
import { passwordOffered } from '../../../shared/session.js';

/**
 * "Confirm with your passkey" before a protected action — or with the app code, for people who sign in with password + code. The passkey
 * is only asked for after a click in the dialog — browsers (Safari) want a click right before. Resolves true when confirmed, false when
 * cancelled.
 */
export async function confirmPasskey() {
    const [found, oidc] = await Promise.all([
        // without an answer: the passkey, which most people have — the server decides anyway whether it confirms
        loadSignInWays().catch(() => ({ passkeys: 1, password: false })),
        // without an answer: no way through the provider
        loadMyOidc().catch(() => ({ available: false }))]);
    // only passkeys: the app code is refused, so it is not offered; the login only when the person is connected with it
    const ways = { ...found, password: found.password && passwordOffered(), oidc: null };
    if (oidc.available && oidc.connected) {
        ways.oidc = oidc.name;
    }
    return openDialog(({ close, draw }) => {
        let busy = false;
        let error = null;
        const run = async (step, toError) => {
            busy = true;
            error = null;
            draw();
            try {
                await step();
                close(true);
            } catch (err) {
                busy = false;
                error = toError(err);
                draw();
            }
        };
        const withPasskey = () => run(confirmWithPasskey, passkeyError);
        // at the provider: the browser leaves the admin and comes back here (OidcReturn) — what waited for the confirmation is done again by hand
        const withLogin = async () => {
            busy = true;
            error = null;
            draw();
            try {
                const go = await startOidcConfirm();
                sessionStorage.setItem(RETURN_KEY, location.pathname + location.hash);
                location.assign(go);
            } catch (err) {
                busy = false;
                error = errorText(err);
                draw();
            }
        };
        const withCode = (event) => {
            event.preventDefault();
            const code = event.target.elements.code.value.trim();
            return run(() => confirmWithCode(code), (err) => errorText(err, 'auth.failed'));
        };
        return {
            view: () => html`
                <div class="pf-dialog-scrim" @click="${(event) => { if (event.target === event.currentTarget) { close(false); } }}">
                    <div class="pf-dialog" role="dialog" aria-modal="true"
                        aria-labelledby="cayu-confirm-passkey-title" aria-describedby="cayu-confirm-passkey-text">
                        <h2 class="pf-dialog__title" id="cayu-confirm-passkey-title">${get('auth.confirmTitle')}</h2>
                        <p class="pf-dialog__text" id="cayu-confirm-passkey-text">
                            ${ways.passkeys > 0 ? get('auth.confirmText') : get('password.confirmText')}
                        </p>
                        ${errorBanner(error)}
                        ${ways.password ? html`
                            <form class="cayu-auth__form" id="cayu-confirm-code-form" @submit="${withCode}">
                                <div class="pf-field">
                                    <label class="pf-field__label" for="cayu-confirm-code">${get('password.code')}</label>
                                    <span class="pf-hint" id="cayu-confirm-code-hint">${get('password.signInCodeHint')}</span>
                                    <input class="pf-input" id="cayu-confirm-code" name="code" required maxlength="20" data-code
                                        autocomplete="one-time-code" autocapitalize="none" spellcheck="false" aria-describedby="cayu-confirm-code-hint">
                                </div>
                            </form>` : ''}
                        <div class="pf-dialog__actions">
                            <button class="pf-btn pf-btn--text" @click="${() => close(false)}">${get('common.cancel')}</button>
                            ${ways.passkeys > 0 ? html`
                                <button class="pf-btn ${ways.password ? 'pf-btn--outlined' : 'pf-btn--filled'}" data-confirm ?disabled="${busy}"
                                    @click="${withPasskey}">${icon('key')} ${get('auth.confirmButton')}</button>` : ''}
                            ${ways.oidc ? html`
                                <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${withLogin}">
                                    ${icon('world')} ${get('auth.oidcConfirm', { name: ways.oidc })}
                                </button>` : ''}
                            ${ways.password ? html`
                                <button type="submit" form="cayu-confirm-code-form" class="pf-btn pf-btn--filled" ?disabled="${busy}">
                                    ${icon('lock')} ${get('password.confirmButton')}
                                </button>` : ''}
                        </div>
                    </div>
                </div>`,
            focus: ways.password ? '[data-code]' : '[data-confirm]',
        };
    }, { escapeResult: false });
}

/** For actions that are no request of the admin (a download): ask first if needed. */
export async function ensureConfirmed() {
    const confirmed = await loadConfirmed();
    return confirmed || confirmPasskey();
}
