import { html, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { baseLanguage, isEasy } from '../../../shared/utils/views.js';
import { deleteMedia, isImage, isVideo, mediaUrl, updateMedia } from '../control/MediaControl.js';
import { focusInAdmin } from '../../../shared/utils/focus.js';

function viewLabel(view) {
    const language = baseLanguage(view).toUpperCase();
    return isEasy(view) ? `${language} ${get('views.easy')}` : language;
}

/**
 * Details of a medium: preview, name, alt text per language view, delete.
 * Resolves 'saved', 'deleted' or null (cancelled).
 */
export function mediaDetailDialog(media, views) {
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const host = document.createElement('div');
        document.body.appendChild(host);
        let error = null;
        let saving = false;
        const close = (result) => {
            document.removeEventListener('keydown', onKey);
            render(html``, host);
            host.remove();
            opener?.focus?.();
            resolve(result);
        };
        const onKey = (e) => {
            if (e.key === 'Escape' && !document.querySelector('[role="alertdialog"]')) {
                close(null);
            }
        };
        const save = async (e) => {
            e.preventDefault();
            const form = e.target;
            // texts of a language switched off are not shown, but stay (switched on again, they are back)
            const altTexts = { ...(media.altTexts ?? {}) };
            views.forEach(view => { altTexts[view] = form.elements[`alt-${view}`]?.value ?? ''; });
            saving = true;
            draw();
            try {
                await updateMedia(media.id, { fileName: form.elements.fileName.value, altTexts });
                close('saved');
            } catch (err) {
                saving = false;
                error = get(errorCode(err) ? `errors.${errorCode(err)}` : 'errors.generic');
                draw();
            }
        };
        const remove = async () => {
            if (!await confirmDialog({ title: get('media.deleteTitle'), text: get('media.deleteText', { name: media.fileName }),
                confirmLabel: get('pages.delete.confirm'), danger: true })) {
                return;
            }
            try {
                await deleteMedia(media.id);
                close('deleted');
            } catch (err) {
                error = errorCode(err) === 'media.inUse' ? get('errors.media.inUse') : get('errors.generic');
                draw();
            }
        };
        const draw = () => render(html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog cayu-media-detail" role="dialog" aria-modal="true" aria-labelledby="cayu-media-title" @submit="${save}">
                    <h2 class="pf-dialog__title" id="cayu-media-title">${get('media.details')}</h2>
                    ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                    <div class="cayu-media-detail__preview">
                        ${isImage(media) ? html`<img src="${mediaUrl(media, 960)}" alt="">`
                            : isVideo(media) ? html`<video src="${mediaUrl(media)}" controls preload="metadata"></video>`
                            : html`<span>${media.fileName}</span>`}
                    </div>
                    <p class="pf-dialog__text">
                        ${media.width ? `${media.width} × ${media.height} px · ` : ''}${Math.max(1, Math.round(media.sizeBytes / 1024))} KB
                        ${media.variants?.length ? html`<br>${get('media.variants', { widths: media.variants.join(', ') })}` : ''}
                    </p>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-media-name">${get('media.fileName')}</label>
                        <input class="pf-input" id="cayu-media-name" name="fileName" required maxlength="255"
                            .value="${media.fileName.replace(/\.[a-z0-9]+$/, '')}">
                    </div>
                    ${isImage(media) ? html`
                        <p class="pf-field__hint" id="cayu-alt-hint">${get('media.altHint')}</p>
                        ${views.map(view => html`
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-alt-${view}">${get('media.altFor', { view: viewLabel(view) })}</label>
                                <input class="pf-input" id="cayu-alt-${view}" name="alt-${view}" maxlength="300"
                                    aria-describedby="cayu-alt-hint" .value="${media.altTexts?.[view] ?? ''}">
                            </div>`)}
                    ` : ''}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--danger cayu-media-detail__delete" @click="${remove}">${get('pages.delete.confirm')}</button>
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                    </div>
                </form>
            </div>
        `, host);
        document.addEventListener('keydown', onKey);
        draw();
        focusInAdmin(host.querySelector('#cayu-media-name'));
    });
}
