import { html, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import './RichTextField.js';

/** One website icon as SVG (inner drawing from the server's fixed set), in the text colour. */
export function siteIcon(inner) {
    return html`<cayu-html class="cayu-site-icon" .html="${`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24"
        fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"
        focusable="false">${inner}</svg>`}"></cayu-html>`;
}

/**
 * Chooses one of the website icons (or none). Resolves the name, '' for "no icon", or null on cancel. Every icon is a
 * button named after what it shows; arrow keys move through the grid, Escape cancels.
 */
export function iconDialog({ icons, current }) {
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const host = document.createElement('div');
        document.body.appendChild(host);
        const close = (result) => {
            document.removeEventListener('keydown', onKey);
            render(html``, host);
            host.remove();
            opener?.focus?.();
            resolve(result);
        };
        const onKey = (e) => {
            if (e.key === 'Escape') {
                close(null);
            }
        };
        // arrow keys through the grid (as many columns as fit)
        const move = (e) => {
            const buttons = [...host.querySelectorAll('.cayu-icon-choice')];
            const index = buttons.indexOf(document.activeElement);
            if (index < 0) {
                return;
            }
            const columns = Math.max(1, Math.round(buttons[0].parentElement.clientWidth / buttons[0].offsetWidth));
            const step = { ArrowRight: 1, ArrowLeft: -1, ArrowDown: columns, ArrowUp: -columns }[e.key];
            if (step) {
                e.preventDefault();
                buttons[Math.max(0, Math.min(buttons.length - 1, index + step))].focus();
            }
        };
        document.addEventListener('keydown', onKey);
        render(html`
            <div class="pf-dialog-scrim" @click="${(e) => { if (e.target === e.currentTarget) { close(null); } }}">
                <div class="pf-dialog cayu-icon-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-icon-title">
                    <h2 class="pf-dialog__title" id="cayu-icon-title">${get('editor.iconChoose')}</h2>
                    <div class="cayu-icon-grid" @keydown="${move}">
                        <button type="button" class="cayu-icon-choice cayu-icon-choice--none" aria-pressed="${!current}"
                            @click="${() => close('')}">${get('editor.iconNone')}</button>
                        ${Object.entries(icons).map(([name, inner]) => html`
                            <button type="button" class="cayu-icon-choice" aria-pressed="${name === current}"
                                aria-label="${get(`icons.${name}`)}" title="${get(`icons.${name}`)}"
                                @click="${() => close(name)}">${siteIcon(inner)}</button>`)}
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                    </div>
                </div>
            </div>
        `, host);
        (host.querySelector('.cayu-icon-choice[aria-pressed="true"]') ?? host.querySelector('.cayu-icon-choice')).focus();
    });
}

/**
 * A field "icon": the chosen icon (if any), "Choose"/"Change" (opens the dialog) and "Remove". labelId names the
 * field for the buttons; onChange(name or null).
 */
export function iconField({ labelId, icons, value, onChange }) {
    const inner = value ? icons?.[value] : null;
    const choose = async () => {
        const name = await iconDialog({ icons, current: value });
        if (name !== null) {
            onChange(name || null);
        }
    };
    return html`
        <div class="cayu-panel__actions cayu-icon-field">
            ${inner ? html`<span class="cayu-icon-field__preview" role="img" aria-label="${get(`icons.${value}`)}">${siteIcon(inner)}</span>` : ''}
            <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="${labelId}"
                @click="${choose}">${get(value ? 'editor.change' : 'editor.choose')}</button>
            ${value ? html`<button type="button" class="pf-btn pf-btn--text" aria-describedby="${labelId}"
                @click="${() => onChange(null)}">${get('editor.remove')}</button>` : ''}
        </div>`;
}
