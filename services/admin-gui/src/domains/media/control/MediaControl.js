import { errorInfo, get, post, put, remove } from '../../../shared/services/Action.js';
import axios from '../../../libs/axios.min.js';
import { maxUploadBytes } from '../entity/MediaFiles.js';

// the requests of the media library; what only looks at a medium (its address, its kind) is in entity/MediaFiles.js

export const loadMedia   = ()         => get('/api/admin/media').then(response => response.data);
export const updateMedia = (id, body) => put(`/api/admin/media/${id}`, body).then(response => response.data);
export const deleteMedia = (id)       => remove(`/api/admin/media/${id}`);
/** Which files may be changed here: { all } or { ids } — people with areas change only their own uploads (ticket #34). */
export const loadChangeable = ()      => get('/api/admin/media/changeable').then(response => response.data);

/** Map picture from an address (the server asks OpenStreetMap once) → { mediaId, lat, lon }. */
export const createMap   = (address, language) => post('/api/admin/maps', { address, language }).then(response => response.data);

/** Multipart upload, field "file". */
export function uploadMedia(file) {
    const form = new FormData();
    form.append('file', file, file.name);
    return axios.post('/api/admin/media', form).then(response => response.data);
}

/**
 * Uploads files one after the other: the media that came in, and for each file that did not why — as data
 * ({ name, tooLarge, info }: too large for the server, else the error of the request; uploadErrorText makes the words).
 */
export async function uploadFiles(files) {
    const uploaded = [];
    const errors = [];
    for (const file of files) {
        if (file.size > maxUploadBytes(file)) {
            errors.push({ name: file.name, tooLarge: true, info: null });
            continue;
        }
        try {
            uploaded.push(await uploadMedia(file));
        } catch (err) {
            errors.push({ name: file.name, tooLarge: false, info: errorInfo(err) });
        }
    }
    return { uploaded, errors };
}
