/** Bytes in a kilobyte and a megabyte, as the server counts them (MediaProcessor: 1024). */
const KB = 1024;
const MB = KB * KB;

/** Same limits as the server (MediaProcessor): videos 100 MB, subtitles 512 KB, images and PDF 50 MB. */
const MAX_VIDEO_BYTES = 100 * MB;
const MAX_CAPTIONS_BYTES = 512 * KB;
const MAX_OTHER_BYTES = 50 * MB;

/** Thumbnail / preview URL (smallest version that is at least `width` wide, else the original). */
export function mediaUrl(media, width) {
    const variant = (media.variants ?? []).find(candidate => candidate >= width);
    if (!variant) {
        return `/api/admin/media/${media.id}/file`;
    }
    return `/api/admin/media/${media.id}/file?w=${variant}`;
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

/** The largest file of its kind the server takes. */
export function maxUploadBytes(file) {
    if (file.type.startsWith('video/')) {
        return MAX_VIDEO_BYTES;
    }
    if (file.name.toLowerCase().endsWith('.vtt')) {
        return MAX_CAPTIONS_BYTES;
    }
    return MAX_OTHER_BYTES;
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
