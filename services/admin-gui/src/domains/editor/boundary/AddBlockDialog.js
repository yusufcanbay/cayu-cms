import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { componentSketch, EXTENSION_SKETCH } from './ComponentSketch.js';
import { COMPONENT_GROUPS, groupedSchemas } from '../control/ComponentGroups.js';
import { componentName, isExtension } from '../entity/ComponentName.js';
import { openDialog } from '../../../shared/components/Dialog.js';

/**
 * Choice of a component to insert — by group, every choice with a sketch of how it looks. Resolves the component type,
 * or null when cancelled. groups: those of the page, or the footer's (FOOTER_GROUPS).
 */
export function addBlockDialog(schemas, groups = COMPONENT_GROUPS) {
    return openDialog(({ host, close, draw }) => {
        const view = () => html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-add-block" role="dialog" aria-modal="true" aria-labelledby="cayu-add-title">
                    <h2 class="pf-dialog__title" id="cayu-add-title">${get('editor.addComponent')}</h2>
                    <div class="cayu-add-block__groups">
                        ${groupedSchemas(schemas, groups).map(group => html`
                            <section class="cayu-add-block__group" aria-labelledby="cayu-add-group-${group.key}">
                                <h3 class="cayu-add-block__group-title" id="cayu-add-group-${group.key}">${get(`editor.componentGroups.${group.key}`)}</h3>
                                <ul class="cayu-add-block__list" role="list">
                                    ${group.schemas.map(schema => html`
                                        <li>
                                            <button type="button" class="cayu-add-block__choice" @click="${() => close(schema.type)}">
                                                ${componentSketch(isExtension(schema) ? EXTENSION_SKETCH : schema.type)}
                                                <span class="cayu-add-block__name">${componentName(schema, get, document.documentElement.lang)}</span>
                                                <span class="pf-hint pf-hint--small">${isExtension(schema) ? get('editor.fromExtension', { name: schema.extension }) : get(`componentHints.${schema.type}`)}</span>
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
        `;
        return { view, focus: '.cayu-add-block__choice' };
    });
}
