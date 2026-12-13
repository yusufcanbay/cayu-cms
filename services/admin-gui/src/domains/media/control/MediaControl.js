import { errorInfo, get, post, put, remove } from '../../../shared/services/Action.js';
import axios from '../../../libs/axios.min.js';
import { isSvgFile, maxUploadBytes, svgPictureSize } from '../entity/MediaFiles.js';

// the requests of the media library; what only looks at a medium (its address, its kind) is in entity/MediaFiles.js

export const loadMedia   = ()         => get('/api/admin/media').then(response => response.data);
export const updateMedia = (id, body) => put(`/api/admin/media/${id}`, body).then(response => response.data);
export const deleteMedia = (id)       => remove(`/api/admin/media/${id}`);
/** Which files may be changed here: { all } or { ids } — people with areas change only their own uploads (ticket #34). */
export const loadChangeable = ()      => get('/api/admin/media/changeable').then(response => response.data);

/** Map picture from an address (the server asks OpenStreetMap once) → { mediaId, lat, lon }. */
export const createMap   = (address, language) => post('/api/admin/maps', { address, language }).then(response => response.data);

/** Multipart upload, field "file" — a drawing (SVG) with the picture the browser draws of it in "raster": the server draws no SVG itself. */
export async function uploadMedia(file) {
    const form = new FormData();
    form.append('file', file, file.name);
    if (isSvgFile(file)) {
        const picture = await drawnPicture(file);
        // not drawable here: sent alone — the server says why it refuses it, or takes it without a picture
        if (picture) {
            form.append('raster', picture, 'raster.png');
        }
    }
    const response = await axios.post('/api/admin/media', form);
    return response.data;
}

/** Text as base64 of its UTF-8 bytes — btoa alone takes only Latin-1 (a "ü" in a drawing's text would break it). */
function toBase64(text) {
    const bytes = new TextEncoder().encode(text);
    let binary = '';
    for (const byte of bytes) {
        binary += String.fromCharCode(byte);
    }
    return btoa(binary);
}

/**
 * The drawing as a PNG, drawn by the browser — in an <img>, where an SVG runs no script and loads nothing. Null if it has no size or cannot be
 * drawn.
 */
async function drawnPicture(file) {
    const text = await file.text();
    const root = new DOMParser().parseFromString(text, 'image/svg+xml').documentElement;
    const size = svgPictureSize(root.getAttribute('viewBox'), root.getAttribute('width'), root.getAttribute('height'));
    if (!size) {
        return null;
    }
    try {
        const image = new Image(size.width, size.height);
        // as a data: address — the admin's CSP allows pictures from there (img-src 'self' data:), not from blob:
        image.src = `data:image/svg+xml;base64,${toBase64(text)}`;
        await image.decode();
        const canvas = document.createElement('canvas');
        canvas.width = size.width;
        canvas.height = size.height;
        canvas.getContext('2d').drawImage(image, 0, 0, size.width, size.height);
        return await new Promise(resolve => canvas.toBlob(resolve, 'image/png'));
    } catch {
        // broken or refused by the browser: the server gets the drawing alone and gives the reason
        return null;
    }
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
