import { html, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import './RichTextField.js';
import { focusInAdmin } from '../utils/focus.js';

/*
 * The website icons (cards, buttons, menu): the set comes from the server as { groups: { general: [names], … },
 * icons: { name: inner SVG } } — general and health first.
 */

/** One website icon as SVG (inner drawing from the server's fixed set), in the text colour. */
export function siteIcon(inner) {
    return html`<cayu-html class="cayu-site-icon" .html="${`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24"
        fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"
        focusable="false">${inner}</svg>`}"></cayu-html>`;
}

/** Name of an icon in the admin's language (searchable, read out by screen readers). */
const iconName = (name) => get(`icons.${name}`);

/**
 * Chooses one of the website icons (or none). Resolves the name, '' for "no icon", or null on cancel. A search field
 * filters by name (admin language and the icon's own name) and by search terms (what it is used for), groups have headings, every icon is a button named after
 * what it shows; arrow keys move through the icons, Escape cancels.
 */
export function iconDialog({ set, current }) {
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const host = document.createElement('div');
        document.body.appendChild(host);
        let query = '';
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
        // by name, by what it is used for ("Kontakt" finds phone and mail) and by the icon's own (English) name
        const matches = (name) => {
            const q = query.trim().toLowerCase();
            const keywords = get(`iconKeywords.${name}`);
            return !q || iconName(name).toLowerCase().includes(q) || name.replace(/-/g, ' ').includes(q)
                || (keywords !== `[iconKeywords.${name}]` && keywords.includes(q));
        };
        // arrow keys: left/right through all shown icons, up/down by a row of the grid the focus is in
        const move = (e) => {
            const buttons = [...host.querySelectorAll('.cayu-icon-grid .cayu-icon-choice')];
            const index = buttons.indexOf(document.activeElement);
            if (index < 0) {
                return;
            }
            const grid = buttons[index].parentElement;
            const columns = Math.max(1, Math.round(grid.clientWidth / buttons[index].offsetWidth));
            const step = { ArrowRight: 1, ArrowLeft: -1, ArrowDown: columns, ArrowUp: -columns }[e.key];
            if (step) {
                e.preventDefault();
                buttons[Math.max(0, Math.min(buttons.length - 1, index + step))].focus();
            }
        };
        const draw = () => {
            const groups = Object.entries(set.groups).map(([group, names]) => [group, names.filter(matches)])
                .filter(([, names]) => names.length);
            const count = groups.reduce((sum, [, names]) => sum + names.length, 0);
            render(html`
                <div class="pf-dialog-scrim" @click="${(e) => { if (e.target === e.currentTarget) { close(null); } }}">
                    <div class="pf-dialog cayu-icon-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-icon-title">
                        <h2 class="pf-dialog__title" id="cayu-icon-title">${get('editor.iconChoose')}</h2>
                        <div class="cayu-icon-dialog__top">
                            <label class="pf-field__label" for="cayu-icon-search">${get('editor.iconSearch')}</label>
                            <input class="pf-input" id="cayu-icon-search" type="search" autocomplete="off" .value="${query}"
                                @input="${(e) => { query = e.target.value; draw(); }}">
                            <p class="cayu-icon-dialog__status" role="status">${query.trim()
                                ? get(count === 1 ? 'editor.iconCountOne' : count ? 'editor.iconCount' : 'editor.iconNoMatch', { count }) : ''}</p>
                            <button type="button" class="cayu-icon-choice cayu-icon-choice--none" aria-pressed="${!current}"
                                @click="${() => close('')}">${get('editor.iconNone')}</button>
                        </div>
                        <div class="cayu-icon-dialog__groups" @keydown="${move}">
                            ${groups.map(([group, names]) => html`
                                <section class="cayu-icon-group" aria-labelledby="cayu-icon-group-${group}">
                                    <h3 class="cayu-icon-group__title" id="cayu-icon-group-${group}">${get(`iconGroups.${group}`)}</h3>
                                    <div class="cayu-icon-grid">
                                        ${names.map(name => html`
                                            <button type="button" class="cayu-icon-choice" aria-pressed="${name === current}"
                                                aria-label="${iconName(name)}" title="${iconName(name)}"
                                                @click="${() => close(name)}">${siteIcon(set.icons[name])}</button>`)}
                                    </div>
                                </section>`)}
                        </div>
                        <div class="pf-dialog__actions">
                            <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                        </div>
                    </div>
                </div>
            `, host);
        };
        document.addEventListener('keydown', onKey);
        draw();
        // the chosen icon when there is one (in view), else the search
        const chosen = host.querySelector('.cayu-icon-grid .cayu-icon-choice[aria-pressed="true"]');
        if (chosen) {
            chosen.scrollIntoView({ block: 'center' });
            focusInAdmin(chosen);
        } else {
            focusInAdmin(host.querySelector('#cayu-icon-search'));
        }
    });
}

/**
 * A field "icon": the chosen icon (if any), "Choose"/"Change" (opens the dialog) and "Remove". labelId names the
 * field for the buttons; onChange(name or null).
 */
export function iconField({ labelId, set, value, onChange }) {
    const inner = value ? set?.icons?.[value] : null;
    const choose = async () => {
        const name = await iconDialog({ set, current: value });
        if (name !== null) {
            onChange(name || null);
        }
    };
    return html`
        <div class="cayu-panel__actions cayu-icon-field">
            ${inner ? html`<span class="cayu-icon-field__preview" role="img" aria-label="${iconName(value)}">${siteIcon(inner)}</span>` : ''}
            <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="${labelId}"
                @click="${choose}">${get(value ? 'editor.change' : 'editor.choose')}</button>
            ${value ? html`<button type="button" class="pf-btn pf-btn--text" aria-describedby="${labelId}"
                @click="${() => onChange(null)}">${get('editor.remove')}</button>` : ''}
        </div>`;
}
