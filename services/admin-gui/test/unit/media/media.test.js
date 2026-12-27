import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(), upload: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err.code ?? null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, upload } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { fileIcon, hasPicture, isImage, isSvgFile, LOGO_KIND, MEDIA_KINDS, mayChange, maxUploadBytes, mediaUrl, sizeInKb, SVG_PICTURE_WIDTH,
    svgPictureSize } from '../../../src/domains/media/entity/MediaFiles.js';
import reducer, { mediumChanged, selectMedia } from '../../../src/domains/media/entity/MediaSlice.js';
import { uploadFiles } from '../../../src/domains/media/control/MediaControl.js';
import { loadChangeableMedia, loadLibrary, uploadToLibrary } from '../../../src/domains/media/control/MediaRequests.js';

/** Sizes as the server counts them (MediaProcessor: 1024) and its limits: videos 100 MB, subtitles 512 KB, others 50 MB. */
const KB = 1024;
const MB = KB * KB;
const VIDEO_LIMIT = 100 * MB;
const CAPTIONS_LIMIT = 512 * KB;
const OTHER_LIMIT = 50 * MB;
/** Drawings (SVG) up to 1 MB, as SvgCleaner. */
const SVG_LIMIT = 1 * MB;
/** A drawing three times as wide as high: its picture is a third of SVG_PICTURE_WIDTH high. */
const WIDE_RATIO = 3;

/** The widths the server made of a photo, and widths asked for: below the smallest, between, above the largest. */
const VARIANTS = [480, 960, 1920];
const SMALL_WIDTH = 300;
const MIDDLE_WIDTH = 700;
const HUGE_WIDTH = 4000;

/** Two files came in at once (the message counts them). */
const TWO_FILES = 2;

/** What the code reads of a chosen file: its name, its kind and its size. */
const file = (name, type, size) => ({ name, type, size });

describe('MediaFiles', () => {
    it('asksForTheSmallestVersionThatIsWideEnoughElseTheOriginal', () => {
        const photo = { id: 'm1', variants: VARIANTS };
        expect(mediaUrl(photo, SMALL_WIDTH)).toBe(`/api/admin/media/m1/file?w=${VARIANTS[0]}`);
        expect(mediaUrl(photo, MIDDLE_WIDTH)).toBe(`/api/admin/media/m1/file?w=${VARIANTS[1]}`);
        expect(mediaUrl(photo, HUGE_WIDTH)).toBe('/api/admin/media/m1/file');
        expect(mediaUrl({ id: 'v1' })).toBe('/api/admin/media/v1/file');
    });

    it('knowsTheLimitOfEachKindAndItsIcon', () => {
        expect(maxUploadBytes(file('a.mp4', 'video/mp4', 0))).toBe(VIDEO_LIMIT);
        expect(maxUploadBytes(file('A.VTT', '', 0))).toBe(CAPTIONS_LIMIT);
        expect(maxUploadBytes(file('a.pdf', 'application/pdf', 0))).toBe(OTHER_LIMIT);
        expect([fileIcon({ mimeType: 'video/mp4' }), fileIcon({ mimeType: 'text/vtt' }), fileIcon({ mimeType: 'application/pdf' })])
            .toEqual(['movie', 'badge-cc', 'file-type-pdf']);
        // a tiny file is 1 KB, not 0; otherwise rounded
        expect([sizeInKb(1), sizeInKb(KB + KB / 2)]).toEqual([1, 2]);
    });
});

describe('drawings (SVG)', () => {
    const drawing = { mimeType: 'image/svg+xml' };
    const photo = { mimeType: 'image/png' };

    it('areChosenOnlyAsTheLogo', () => {
        expect([isImage(drawing), hasPicture(drawing), isImage(photo), hasPicture(photo)]).toEqual([false, true, true, true]);
        expect(MEDIA_KINDS.image.matches(drawing)).toBe(false);
        expect(MEDIA_KINDS[LOGO_KIND].matches(drawing)).toBe(true);
        expect(MEDIA_KINDS[LOGO_KIND].matches(photo)).toBe(true);
        expect(MEDIA_KINDS[LOGO_KIND].matches({ mimeType: 'video/mp4' })).toBe(false);
    });

    it('areKnownByTypeOrEndingAndTakenUpToOneMegabyte', () => {
        expect([isSvgFile(file('a.SVG', '', 0)), isSvgFile(file('a', 'image/svg+xml', 0)), isSvgFile(file('a.png', 'image/png', 0))])
            .toEqual([true, true, false]);
        expect(maxUploadBytes(file('logo.svg', 'image/svg+xml', 0))).toBe(SVG_LIMIT);
    });

    it('getAPictureAsWideAsTheHeaderShowsHighAsTheirShape', () => {
        expect(svgPictureSize('0 0 300 100')).toEqual({ width: SVG_PICTURE_WIDTH, height: SVG_PICTURE_WIDTH / WIDE_RATIO });
        expect(svgPictureSize('0,0,300,100')).toEqual({ width: SVG_PICTURE_WIDTH, height: SVG_PICTURE_WIDTH / WIDE_RATIO });
        // no viewBox (or an empty one): width and height in pixels
        expect(svgPictureSize(null, '300px', '100')).toEqual({ width: SVG_PICTURE_WIDTH, height: SVG_PICTURE_WIDTH / WIDE_RATIO });
        expect(svgPictureSize('0 0 0 0', '300', '100')).toEqual({ width: SVG_PICTURE_WIDTH, height: SVG_PICTURE_WIDTH / WIDE_RATIO });
        // a very flat drawing is still one pixel high
        expect(svgPictureSize('0 0 100000 1').height).toBe(1);
        // no size at all: no picture — the server says why
        expect(svgPictureSize(null, null, null)).toBeNull();
        expect(svgPictureSize('0 0 300')).toBeNull();
    });
});

describe('uploadFiles', () => {
    beforeEach(() => {
        upload.mockReset();
    });

    it('uploadsOneAfterTheOtherAndSaysWhyAFileDidNotComeIn', async () => {
        upload.mockResolvedValueOnce({ data: { id: 'new' } }).mockRejectedValueOnce({ code: 'media.type' });
        // real files where they are sent (FormData takes only those), the one refused before sending only says its size
        const files = [new File(['png'], 'ok.png', { type: 'image/png' }), file('big.pdf', 'application/pdf', OTHER_LIMIT + 1),
            new File(['png'], 'bad.png', { type: 'image/png' })];
        const { uploaded, errors } = await uploadFiles(files);
        expect(uploaded).toEqual([{ id: 'new' }]);
        expect(errors).toEqual([{ name: 'big.pdf', tooLarge: true, info: null },
            { name: 'bad.png', tooLarge: false, info: { code: 'media.type', details: {}, cancelled: false, fallbackKey: 'errors.generic' } }]);
        expect(upload).toHaveBeenCalledTimes(files.length - 1);
    });
});

describe('MediaSlice', () => {
    it('keepsTheFileUploadedLastWhenAnOlderListIsAnsweredAfterIt', () => {
        let state = reducer(undefined, loadLibrary.pending('old'));
        state = reducer(state, loadLibrary.pending('new'));
        state = reducer(state, loadLibrary.fulfilled([{ id: 'uploaded' }, { id: 'a' }], 'new'));
        state = reducer(state, loadLibrary.fulfilled([{ id: 'a' }], 'old'));
        expect(selectMedia(state).map(media => media.id)).toEqual(['uploaded', 'a']);
    });

    it('keepsTheMediaByIdAndSaysWhatHappened', () => {
        let state = reducer(undefined, loadLibrary.pending('l1'));
        state = reducer(state, loadLibrary.fulfilled([{ id: 'a' }, { id: 'b' }], 'l1'));
        expect(selectMedia(state).map(media => media.id)).toEqual(['a', 'b']);
        state = reducer(state, uploadToLibrary.pending('u1', []));
        expect(state).toMatchObject({ busy: true, message: null, errors: [] });
        state = reducer(state, uploadToLibrary.fulfilled({ count: TWO_FILES, errors: [{ name: 'x', tooLarge: true }] }, 'u1', []));
        expect(state).toMatchObject({ busy: false, message: { key: 'media.uploaded', values: { count: TWO_FILES } }, errors: [{ name: 'x' }] });
        const nothingNew = reducer(state, uploadToLibrary.fulfilled({ count: 0, errors: [] }, 'u2', []));
        expect(nothingNew.message).toBeNull();
        expect(reducer(state, mediumChanged({ deleted: true, name: 'a.png' })).message).toEqual({ key: 'media.deleted', values: { name: 'a.png' } });
    });

    it('showsWhyTheLibraryCouldNotBeLoaded', async () => {
        apiGet.mockRejectedValue({ code: null });
        await store.dispatch(loadLibrary());
        expect(store.getState().media).toMatchObject({ loading: false, loadError: { fallbackKey: 'errors.load' } });
        // without an answer no buttons to change: the server would refuse anyway
        expect(store.getState().media.changeable).toEqual({ all: false, ids: [] });
    });

    it('showsTheButtonsToChangeOnlyForFilesThatMayBeChanged', () => {
        // nothing known yet: no buttons
        expect(mayChange(reducer(undefined, { type: 'start' }).changeable, { id: 'a' })).toBe(false);
        const own = reducer(reducer(undefined, loadChangeableMedia.pending('c1')), loadChangeableMedia.fulfilled({ all: false, ids: ['a'] }, 'c1')).changeable;
        expect(mayChange(own, { id: 'a' })).toBe(true);
        expect(mayChange(own, { id: 'b' })).toBe(false);
        const all = reducer(reducer(undefined, loadChangeableMedia.pending('c2')), loadChangeableMedia.fulfilled({ all: true, ids: [] }, 'c2')).changeable;
        expect(mayChange(all, { id: 'b' })).toBe(true);
    });
});
