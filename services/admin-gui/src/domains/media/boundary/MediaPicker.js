import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { loadMedia, uploadFiles } from '../control/MediaControl.js';
import { MEDIA_KINDS } from '../entity/MediaFiles.js';
import { mediaGrid } from './MediaGrid.js';
import { dropZone, fileDrop, uploadErrorText } from './UploadButton.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';

/**
 * Choose a medium of one kind (image, video, captions — see MEDIA_KINDS) from the library, or upload a new one right
 * here. Resolves the media id, or null.
 */
export function pickMedia({ language, kind = 'image' }) {
    const { matches, accept } = MEDIA_KINDS[kind];
    return openDialog(({ host, close, draw }) => {
        let items = [];
        let busy = false;
        let errors = [];
        let dragging = false;
        const load = async () => {
            items = (await loadMedia()).filter(matches);
            draw();
        };
        const upload = async (files) => {
            busy = true;
            errors = [];
            draw();
            const { uploaded, errors: failed } = await uploadFiles(files);
            busy = false;
            errors = failed.map(uploadErrorText);
            // one new file: that is the choice
            if (uploaded.length === 1 && failed.length === 0) {
                close(uploaded[0].id);
                return;
            }
            await load();
        };
        const drop = fileDrop((active) => { dragging = active; draw(); }, upload);
        const view = () => html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-media-picker" role="dialog" aria-modal="true" aria-labelledby="cayu-picker-title"
                    @dragenter="${drop.enter}" @dragover="${drop.over}" @dragleave="${drop.leave}" @drop="${drop.drop}">
                    <div class="pf-dialog__header">
                        <h2 class="pf-dialog__title" id="cayu-picker-title">${get(`media.pick.${kind}`)}</h2>
                    </div>
                    ${dropZone({ id: 'cayu-picker-upload', accept, active: dragging, hint: get(`media.drop.hints.${kind}`), onFiles: upload })}
                    <div aria-live="polite">${busy ? html`<div class="pf-banner pf-banner--info">${get('media.uploading')}</div>` : ''}</div>
                    ${errorBanner(errors)}
                    ${items.length === 0 ? html`<div class="pf-empty">${get('media.empty')}</div>`
                        : mediaGrid(items, { language, onPick: (media) => close(media.id) })}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                    </div>
                </div>
            </div>
        `;
        load();
        return { view, focus: '.pf-btn--text' };
    });
}
