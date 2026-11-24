import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { ALL_ACCEPT } from '../entity/MediaFiles.js';
import { infoText } from '../../../shared/utils/errorText.js';

/** Why a file did not come in, in words: too large, or what the server said — with the name of the file. */
export function uploadErrorText(error) {
    if (error.tooLarge) {
        return get('media.errors.tooLargeFile', { name: error.name });
    }
    if (!error.name) {
        return infoText(error.info);
    }
    return `${error.name}: ${infoText(error.info)}`;
}

/**
 * File chooser styled as a button (label + visually hidden input — keyboard and screen readers work as usual).
 */
export function uploadButton({ id, accept = ALL_ACCEPT, onFiles }) {
    return html`
        <label class="pf-btn pf-btn--filled cayu-upload" for="${id}">
            ${icon('upload')} ${get('media.upload')}
        </label>
        <input class="pf-visually-hidden" type="file" id="${id}" multiple accept="${accept}"
            @change="${(event) => { const files = [...event.target.files]; event.target.value = ''; onFiles(files); }}">
    `;
}

/**
 * A visible place to drop files, with the upload button inside (the way for keyboard and screen readers).
 * active = files are being dragged over the area right now (see fileDrop).
 */
export function dropZone({ id, accept = ALL_ACCEPT, active, hint, onFiles }) {
    return html`
        <div class="cayu-dropzone ${active ? 'cayu-dropzone--active' : ''}">
            <span class="cayu-dropzone__icon" aria-hidden="true">${icon('upload', 32)}</span>
            <p class="cayu-dropzone__title">${get(active ? 'media.drop.release' : 'media.drop.title')}</p>
            <div class="cayu-dropzone__or">
                <span>${get('media.drop.or')}</span>
                ${uploadButton({ id, accept, onFiles })}
            </div>
            <p class="pf-hint pf-hint--small cayu-dropzone__hint">${hint}</p>
        </div>
    `;
}

/**
 * Drag and drop of files onto an area (page or dialog): setActive(true) while files are over it, onFiles(files) on drop.
 * Create once per area — it counts enter/leave of the area's children.
 */
export function fileDrop(setActive, onFiles) {
    let depth = 0;
    const hasFiles = (event) => [...(event.dataTransfer?.types ?? [])].includes('Files');
    return {
        enter: (event) => {
            if (hasFiles(event)) {
                depth++;
                setActive(true);
            }
        },
        over: (event) => {
            if (hasFiles(event)) {
                event.preventDefault();
                event.dataTransfer.dropEffect = 'copy';
            }
        },
        leave: (event) => {
            if (hasFiles(event) && --depth <= 0) {
                depth = 0;
                setActive(false);
            }
        },
        drop: (event) => {
            if (hasFiles(event)) {
                event.preventDefault();
                depth = 0;
                setActive(false);
                onFiles([...event.dataTransfer.files]);
            }
        },
    };
}
