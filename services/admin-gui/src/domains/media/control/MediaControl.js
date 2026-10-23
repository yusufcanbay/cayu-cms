import { get, put, remove } from '../../../shared/services/Action.js';
import axios from '../../../libs/axios.min.js';

export const loadMedia   = ()         => get('/api/admin/media').then(r => r.data);
export const updateMedia = (id, body) => put(`/api/admin/media/${id}`, body).then(r => r.data);
export const deleteMedia = (id)       => remove(`/api/admin/media/${id}`);

/** Multipart upload, field "file". */
export function uploadMedia(file) {
    const form = new FormData();
    form.append('file', file, file.name);
    return axios.post('/api/admin/media', form).then(r => r.data);
}

/** Thumbnail / preview URL (smallest version that is at least `width` wide, else the original). */
export function mediaUrl(media, width) {
    const variant = (media.variants ?? []).find(w => w >= width);
    return `/api/admin/media/${media.id}/file${variant ? `?w=${variant}` : ''}`;
}

export const isImage = (media) => media.mimeType?.startsWith('image/');

export const MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
