import { get, post, put, remove } from '../../../shared/services/Action.js';
import axios from '../../../libs/axios.min.js';

export const loadMedia   = ()         => get('/api/admin/media').then(response => response.data);
export const updateMedia = (id, body) => put(`/api/admin/media/${id}`, body).then(response => response.data);
export const deleteMedia = (id)       => remove(`/api/admin/media/${id}`);

/** Map picture from an address (the server asks OpenStreetMap once) → { mediaId, lat, lon }. */
export const createMap   = (address, language) => post('/api/admin/maps', { address, language }).then(response => response.data);

/** Multipart upload, field "file". */
export function uploadMedia(file) {
    const form = new FormData();
    form.append('file', file, file.name);
    return axios.post('/api/admin/media', form).then(response => response.data);
}

/** Thumbnail / preview URL (smallest version that is at least `width` wide, else the original). */
export function mediaUrl(media, width) {
    const variant = (media.variants ?? []).find(candidate => candidate >= width);
    return `/api/admin/media/${media.id}/file${variant ? `?w=${variant}` : ''}`;
}

export const isImage = (media) => media.mimeType?.startsWith('image/');
export const isVideo = (media) => media.mimeType?.startsWith('video/');
export const isCaptions = (media) => media.mimeType === 'text/vtt';

/** Media kinds of component fields ("accept" in the schema): which media fit and which files the chooser offers. */
export const MEDIA_KINDS = {
    image:    { matches: isImage, accept: 'image/jpeg,image/png,image/webp' },
    video:    { matches: isVideo, accept: 'video/mp4,video/webm,video/quicktime' },
    captions: { matches: isCaptions, accept: '.vtt,text/vtt' },
};

/** Everything the media library takes. */
export const ALL_ACCEPT = 'image/jpeg,image/png,image/webp,application/pdf,video/mp4,video/webm,video/quicktime,.vtt,text/vtt';

/** Same limits as the server (MediaProcessor): videos 100 MB, subtitles 512 KB, images and PDF 50 MB. */
export function maxUploadBytes(file) {
    if (file.type.startsWith('video/')) {
        return 100 * 1024 * 1024;
    }
    if (file.name.toLowerCase().endsWith('.vtt')) {
        return 512 * 1024;
    }
    return 50 * 1024 * 1024;
}

/** Icon of a medium that has no image preview. */
export const fileIcon = (media) => isVideo(media) ? 'movie' : isCaptions(media) ? 'badge-cc' : 'file-type-pdf';
