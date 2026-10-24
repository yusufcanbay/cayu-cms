import { html, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { MEDIA_KINDS, loadMedia } from '../control/MediaControl.js';
import { mediaGrid } from './MediaGrid.js';
import { uploadButton } from './UploadButton.js';

/**
 * Choose a medium of one kind (image, video, captions — see MEDIA_KINDS) from the library, or upload a new one right
 * here. Resolves the media id, or null.
 */
export function pickMedia({ language, kind = 'image' }) {
    const { matches, accept } = MEDIA_KINDS[kind];
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const host = document.createElement('div');
        document.body.appendChild(host);
        let items = [];
        let busy = false;
        let errors = [];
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
        const load = async () => {
            items = (await loadMedia()).filter(matches);
            draw();
        };
        const draw = () => render(html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-media-picker" role="dialog" aria-modal="true" aria-labelledby="cayu-picker-title">
                    <div class="pf-dialog__header">
                        <h2 class="pf-dialog__title" id="cayu-picker-title">${get(`media.pick.${kind}`)}</h2>
                        ${uploadButton({
                            id: 'cayu-picker-upload', accept,
                            onStart: () => { busy = true; errors = []; draw(); },
                            onDone: async (uploaded, failed) => {
                                busy = false;
                                errors = failed;
                                if (uploaded.length === 1 && failed.length === 0) {
                                    close(uploaded[0].id);
                                    return;
                                }
                                await load();
                            },
                        })}
                    </div>
                    <div aria-live="polite">${busy ? html`<div class="pf-banner pf-banner--info">${get('media.uploading')}</div>` : ''}</div>
                    ${errors.length ? html`<div class="pf-banner pf-banner--error" role="alert">${errors.map(e => html`<div>${e}</div>`)}</div>` : ''}
                    ${items.length === 0 ? html`<div class="pf-empty">${get('media.empty')}</div>`
                        : mediaGrid(items, { language, onPick: (media) => close(media.id) })}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                    </div>
                </div>
            </div>
        `, host);
        document.addEventListener('keydown', onKey);
        draw();
        host.querySelector('.pf-btn--text').focus();
        load();
    });
}
