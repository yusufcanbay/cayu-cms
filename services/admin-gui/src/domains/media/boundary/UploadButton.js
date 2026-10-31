import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorCode } from '../../../shared/services/Action.js';
import { ALL_ACCEPT, maxUploadBytes, uploadMedia } from '../control/MediaControl.js';

/**
 * Uploads files one after the other; reports with onDone(uploaded, errors). Used by the button and by drag & drop.
 */
export async function uploadFiles(files, { onStart, onDone }) {
    onStart?.();
    const uploaded = [];
    const errors = [];
    for (const file of files) {
        if (file.size > maxUploadBytes(file)) {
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
export function uploadButton({ id, accept = ALL_ACCEPT, onStart, onDone }) {
    return html`
        <label class="pf-btn pf-btn--filled cayu-upload" for="${id}">
            ${icon('upload')} ${get('media.upload')}
        </label>
        <input class="pf-visually-hidden" type="file" id="${id}" multiple accept="${accept}"
            @change="${(e) => { const files = [...e.target.files]; e.target.value = ''; uploadFiles(files, { onStart, onDone }); }}">
    `;
}

/**
 * A visible place to drop files, with the upload button inside (the way for keyboard and screen readers).
 * active = files are being dragged over the area right now (see fileDrop).
 */
export function dropZone({ id, accept = ALL_ACCEPT, active, hint, onStart, onDone }) {
    return html`
        <div class="cayu-dropzone ${active ? 'cayu-dropzone--active' : ''}">
            <span class="cayu-dropzone__icon" aria-hidden="true">${icon('upload', 32)}</span>
            <p class="cayu-dropzone__title">${get(active ? 'media.drop.release' : 'media.drop.title')}</p>
            <div class="cayu-dropzone__or">
                <span>${get('media.drop.or')}</span>
                ${uploadButton({ id, accept, onStart, onDone })}
            </div>
            <p class="pf-hint pf-hint--small cayu-dropzone__hint">${hint}</p>
        </div>
    `;
}

/**
 * Drag and drop of files onto an area (page or dialog): setActive(true) while files are over it, upload on drop.
 * Create once per area — it counts enter/leave of the area's children.
 */
export function fileDrop(setActive, handlers) {
    let depth = 0;
    const hasFiles = (e) => [...(e.dataTransfer?.types ?? [])].includes('Files');
    return {
        enter: (e) => {
            if (hasFiles(e)) {
                depth++;
                setActive(true);
            }
        },
        over: (e) => {
            if (hasFiles(e)) {
                e.preventDefault();
                e.dataTransfer.dropEffect = 'copy';
            }
        },
        leave: (e) => {
            if (hasFiles(e) && --depth <= 0) {
                depth = 0;
                setActive(false);
            }
        },
        drop: (e) => {
            if (hasFiles(e)) {
                e.preventDefault();
                depth = 0;
                setActive(false);
                uploadFiles([...e.dataTransfer.files], handlers());
            }
        },
    };
}
