import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';

/** Date and time in the language of the admin, e.g. "25.10.2026, 16:05". */
export const formatDateTime = (iso) => new Intl.DateTimeFormat(document.documentElement.lang || 'de',
    { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));

/*
 * Earlier states of the page, newest first. The newest one is the current draft (every save goes into it); the
 * others can be looked at in the preview and restored from there.
 *
 * ctx: { revisions (null while loading), viewingId, onView(revision) }
 */
export function versionsPanel(ctx) {
    const { revisions, viewingId } = ctx;
    if (!revisions) {
        return html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>`;
    }
    return html`
        <p class="pf-field__hint">${get('editor.versions.hint')}</p>
        <ol class="cayu-versions" role="list">
            ${revisions.map((revision, index) => {
                const date = formatDateTime(revision.dateModified);
                return html`
                    <li class="cayu-versions__item ${revision.id === viewingId ? 'cayu-versions__item--viewing' : ''}"
                        aria-current="${revision.id === viewingId ? 'true' : 'false'}">
                        <span class="cayu-versions__date">${date}</span>
                        <span class="cayu-versions__meta">
                            ${get(`editor.versions.reason.${revision.reason}`)}${revision.userName
                                ? ` · ${get('editor.versions.by', { name: revision.userName })}` : ''}
                        </span>
                        ${index === 0
                            ? html`<span class="cayu-versions__current">${get('editor.versions.current')}</span>`
                            : html`
                                <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                    aria-label="${get('editor.versions.viewLabel', { date })}"
                                    @click="${() => ctx.onView(revision)}">${get('editor.versions.view')}</button>`}
                    </li>`;
            })}
        </ol>
    `;
}
