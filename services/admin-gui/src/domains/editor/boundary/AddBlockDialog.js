import { html, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { componentSketch } from './ComponentSketch.js';
import { groupedSchemas } from '../control/ComponentGroups.js';

/**
 * Choice of a component to insert — by group, every choice with a sketch of how it looks. Resolves the component type,
 * or null when cancelled.
 */
export function addBlockDialog(schemas) {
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
        document.addEventListener('keydown', onKey);
        render(html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-add-block" role="dialog" aria-modal="true" aria-labelledby="cayu-add-title">
                    <h2 class="pf-dialog__title" id="cayu-add-title">${get('editor.addComponent')}</h2>
                    <div class="cayu-add-block__groups">
                        ${groupedSchemas(schemas).map(group => html`
                            <section class="cayu-add-block__group" aria-labelledby="cayu-add-group-${group.key}">
                                <h3 class="cayu-add-block__group-title" id="cayu-add-group-${group.key}">${get(`editor.componentGroups.${group.key}`)}</h3>
                                <ul class="cayu-add-block__list" role="list">
                                    ${group.schemas.map(schema => html`
                                        <li>
                                            <button type="button" class="cayu-add-block__choice" @click="${() => close(schema.type)}">
                                                ${componentSketch(schema.type)}
                                                <span class="cayu-add-block__name">${get(`components.${schema.type}`)}</span>
                                                <span class="cayu-add-block__hint">${get(`componentHints.${schema.type}`)}</span>
                                            </button>
                                        </li>
                                    `)}
                                </ul>
                            </section>
                        `)}
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                    </div>
                </div>
            </div>
        `, host);
        // opened from the editor frame: Firefox keeps the focus in the frame unless the window takes it back first
        window.focus();
        host.querySelector('.cayu-add-block__choice')?.focus();
    });
}
