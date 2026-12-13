/** Bytes in a kilobyte and a megabyte, as the server counts them (MediaProcessor: 1024). */
const KB = 1024;
const MB = KB * KB;

/** Same limits as the server (MediaProcessor): videos 100 MB, subtitles 512 KB, images and PDF 50 MB. */
const MAX_VIDEO_BYTES = 100 * MB;
const MAX_CAPTIONS_BYTES = 512 * KB;
const MAX_OTHER_BYTES = 50 * MB;
/** Drawings (SVG) up to 1 MB, as the server (SvgCleaner) — a logo is a few kilobytes. */
const MAX_SVG_BYTES = 1 * MB;
const SVG_TYPE = 'image/svg+xml';

/** Width of the picture the browser draws of a drawing for the server (the logo's version in the header, SiteLayout.LOGO_WIDTH). */
export const SVG_PICTURE_WIDTH = 480;

/** Thumbnail / preview URL (smallest version that is at least `width` wide, else the original). */
export function mediaUrl(media, width) {
    const variant = (media.variants ?? []).find(candidate => candidate >= width);
    if (!variant) {
        return `/api/admin/media/${media.id}/file`;
    }
    return `/api/admin/media/${media.id}/file?w=${variant}`;
}

/** A drawing (SVG) — only ever the logo (ticket #43). */
export const isSvg = (media) => media.mimeType === SVG_TYPE;
/** A picture for the blocks: images, but no drawings. */
export const isImage = (media) => Boolean(media.mimeType?.startsWith('image/')) && !isSvg(media);
/** What a preview can show as a picture: images and drawings. */
export const hasPicture = (media) => isImage(media) || isSvg(media);
/** A file chosen to upload is a drawing — by its type, or by its ending where the system names no type. */
export const isSvgFile = (file) => file.type === SVG_TYPE || file.name.toLowerCase().endsWith('.svg');
export const isVideo = (media) => media.mimeType?.startsWith('video/');
export const isCaptions = (media) => media.mimeType === 'text/vtt';

/** The kind for choosing the logo: pictures and drawings (SVG) — the only place a drawing is chosen. */
export const LOGO_KIND = 'logo';

/** Media kinds of component fields ("accept" in the schema): which media fit and which files the chooser offers. */
export const MEDIA_KINDS = {
    image:    { matches: isImage, accept: 'image/jpeg,image/png,image/webp' },
    video:    { matches: isVideo, accept: 'video/mp4,video/webm,video/quicktime' },
    captions: { matches: isCaptions, accept: '.vtt,text/vtt' },
    // the logo of the website may also be a drawing (ticket #43)
    [LOGO_KIND]: { matches: hasPicture, accept: 'image/jpeg,image/png,image/webp,image/svg+xml,.svg' },
};

/** Everything the media library takes. */
export const ALL_ACCEPT = 'image/jpeg,image/png,image/webp,image/svg+xml,.svg,application/pdf,video/mp4,video/webm,video/quicktime,.vtt,text/vtt';

/** The largest file of its kind the server takes. */
export function maxUploadBytes(file) {
    if (file.type.startsWith('video/')) {
        return MAX_VIDEO_BYTES;
    }
    if (isSvgFile(file)) {
        return MAX_SVG_BYTES;
    }
    if (file.name.toLowerCase().endsWith('.vtt')) {
        return MAX_CAPTIONS_BYTES;
    }
    return MAX_OTHER_BYTES;
}

/** A viewBox has four numbers: x, y, width, height — the last two are its size. */
const VIEW_BOX_PARTS = 4;
const VIEW_BOX_WIDTH = 2;
const VIEW_BOX_HEIGHT = 3;

/**
 * Size of the browser's picture of a drawing: SVG_PICTURE_WIDTH wide, high as the drawing's viewBox (else width and height) says — null if
 * neither gives a size (the server then says why it refuses the drawing).
 */
export function svgPictureSize(viewBox, width, height) {
    // the numbers apart by blanks or commas: "0 0 64 32" and "0,0,64,32" alike
    const box = (viewBox ?? '').trim().split(/[\s,]+/).map(Number);
    const [boxWidth, boxHeight] = [box[VIEW_BOX_WIDTH], box[VIEW_BOX_HEIGHT]];
    let ratio = null;
    if (box.length === VIEW_BOX_PARTS && boxWidth > 0 && boxHeight > 0) {
        ratio = boxHeight / boxWidth;
    } else if (parseFloat(width) > 0 && parseFloat(height) > 0) {
        ratio = parseFloat(height) / parseFloat(width);
    }
    if (ratio === null) {
        return null;
    }
    return { width: SVG_PICTURE_WIDTH, height: Math.max(1, Math.round(SVG_PICTURE_WIDTH * ratio)) };
}

/** Icon of a medium that has no image preview. */
export function fileIcon(media) {
    if (isVideo(media)) {
        return 'movie';
    }
    if (isCaptions(media)) {
        return 'badge-cc';
    }
    return 'file-type-pdf';
}

/** Whether this file may be changed and deleted here: all, or one of the person's own uploads (ticket #34). */
export const mayChange = (changeable, media) => changeable.all || changeable.ids.includes(media.id);

/** The size as people read it, in whole KB — at least 1, a tiny file is not "0 KB". */
export const sizeInKb = (bytes) => Math.max(1, Math.round(bytes / KB));
