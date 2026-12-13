import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { baseLanguage, isEasy } from '../../../shared/utils/views.js';
import { deleteMedia, updateMedia } from '../control/MediaControl.js';
import { hasPicture, isImage, isVideo, mediaUrl, sizeInKb } from '../entity/MediaFiles.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';

/** Width of the preview asked for: the whole width of the dialog, sharp also on screens with dense pixels. */
const DETAIL_PREVIEW_WIDTH = 960;

function viewLabel(view) {
    const language = baseLanguage(view).toUpperCase();
    return isEasy(view) ? `${language} ${get('views.easy')}` : language;
}

/**
 * Details of a medium: preview, name, alt text per language view, delete.
 * Resolves 'saved', 'deleted' or null (cancelled). Not changeable (someone else's upload, ticket #34): only shown, without save or delete.
 */
export function mediaDetailDialog(media, views, changeable) {
    return openDialog(({ host, close, draw }) => {
        let error = null;
        let saving = false;
        const save = async (event) => {
            event.preventDefault();
            const form = event.target;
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
                error = errorText(err);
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
        const view = () => html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog cayu-media-detail" role="dialog" aria-modal="true" aria-labelledby="cayu-media-title" @submit="${save}">
                    <h2 class="pf-dialog__title" id="cayu-media-title">${get('media.details')}</h2>
                    ${errorBanner(error)}
                    ${changeable ? '' : html`<p class="pf-banner pf-banner--info">${get('media.notOwn')}</p>`}
                    <div class="cayu-media-detail__preview">
                        ${hasPicture(media) ? html`<img src="${mediaUrl(media, DETAIL_PREVIEW_WIDTH)}" alt="">`
                            : isVideo(media) ? html`<video src="${mediaUrl(media)}" controls preload="metadata"></video>`
                            : html`<span>${media.fileName}</span>`}
                    </div>
                    <p class="pf-dialog__text">
                        ${media.width ? `${media.width} × ${media.height} px · ` : ''}${sizeInKb(media.sizeBytes)} KB
                        ${media.variants?.length ? html`<br>${get('media.variants', { widths: media.variants.join(', ') })}` : ''}
                    </p>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-media-name">${get('media.fileName')}</label>
                        <input class="pf-input" id="cayu-media-name" name="fileName" required maxlength="255" ?readonly="${!changeable}"
                            .value="${media.fileName.replace(/\.[a-z0-9]+$/, '')}">
                    </div>
                    ${isImage(media) ? html`
                        <p class="pf-hint" id="cayu-alt-hint">${get('media.altHint')}</p>
                        ${views.map(view => html`
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-alt-${view}">${get('media.altFor', { view: viewLabel(view) })}</label>
                                <input class="pf-input" id="cayu-alt-${view}" name="alt-${view}" maxlength="300"
                                    aria-describedby="cayu-alt-hint" ?readonly="${!changeable}" .value="${media.altTexts?.[view] ?? ''}">
                            </div>`)}
                    ` : ''}
                    <div class="pf-dialog__actions">
                        ${changeable ? html`
                            <button type="button" class="pf-btn pf-btn--danger cayu-media-detail__delete" @click="${remove}">${get('pages.delete.confirm')}</button>
                            <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                        ` : html`<button type="button" class="pf-btn pf-btn--filled" @click="${() => close(null)}">${get('common.close')}</button>`}
                    </div>
                </form>
            </div>
        `;
        return { view, focus: '#cayu-media-name' };
    });
}
