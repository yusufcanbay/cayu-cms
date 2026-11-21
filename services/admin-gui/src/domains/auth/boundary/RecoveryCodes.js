import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';

/** The recovery codes, shown once: to write down or print. */
export function recoveryCodesView(codes) {
    return html`
        <div class="cayu-recovery">
            <p class="pf-banner pf-banner--info">${get('password.codesText')}</p>
            <ol class="cayu-recovery__codes" aria-label="${get('password.codesTitle')}">
                ${codes.map(code => html`<li class="cayu-recovery__code">${code}</li>`)}
            </ol>
            <div class="pf-section__actions cayu-recovery__actions">
                <button type="button" class="pf-btn pf-btn--outlined" @click="${() => window.print()}">
                    ${icon('printer')} ${get('password.print')}
                </button>
            </div>
        </div>`;
}
