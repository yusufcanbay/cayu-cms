import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorCode } from '../../../shared/services/Action.js';
import { MAX_UPLOAD_BYTES, uploadMedia } from '../control/MediaControl.js';

/**
 * Uploads files one after the other; reports with onDone(uploaded, errors). Used by the button and by drag & drop.
 */
export async function uploadFiles(files, { onStart, onDone }) {
    onStart?.();
    const uploaded = [];
    const errors = [];
    for (const file of files) {
        if (file.size > MAX_UPLOAD_BYTES) {
            errors.push(get('media.errors.tooLargeFile', { name: file.name }));
            continue;
        }
        try {
            uploaded.push(await uploadMedia(file));
        } catch (err) {
            const code = errorCode(err);
            const text = code ? get(`errors.${code}`) : get('errors.generic');
            errors.push(`${file.name}: ${text.startsWith('[') ? get('errors.generic') : text}`);
        }
    }
    onDone(uploaded, errors);
}

/**
 * File chooser styled as a button (label + visually hidden input — keyboard and screen readers work as usual).
 */
export function uploadButton({ id, accept = 'image/jpeg,image/png,image/webp,application/pdf', onStart, onDone }) {
    return html`
        <label class="pf-btn pf-btn--filled cayu-upload" for="${id}">
            ${icon('upload')} ${get('media.upload')}
        </label>
        <input class="pf-visually-hidden" type="file" id="${id}" multiple accept="${accept}"
            @change="${(e) => { const files = [...e.target.files]; e.target.value = ''; uploadFiles(files, { onStart, onDone }); }}">
    `;
}
