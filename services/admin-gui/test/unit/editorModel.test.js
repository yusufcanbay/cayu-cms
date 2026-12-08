import { describe, expect, it } from 'vitest';
import { blockNotices, fieldSchema, moveBlock, moveBlockTo, newBlock, parsePath, readValue, uniqueId, writeValue } from '../../src/domains/editor/entity/EditorModel.js';

const CARDS = {
    type: 'cards',
    fields: {
        heading: { kind: 'text', translatable: true },
        items: { kind: 'list', required: true, fields: { title: { kind: 'text', translatable: true }, link: { kind: 'url' } } },
    },
};

describe('EditorModel', () => {
    it('parsesListPaths', () => {
        expect(parsePath('items[12].title')).toEqual(['items', 12, 'title']);
        expect(parsePath('heading')).toEqual(['heading']);
    });

    it('findsNestedFieldSchemas', () => {
        expect(fieldSchema(CARDS, 'items[0].link').kind).toBe('url');
        expect(fieldSchema(CARDS, 'items[0].nope')).toBeNull();
    });

    it('writesAndReadsTranslatableValuesPerView', () => {
        const block = { type: 'cards', id: 'b1', data: {} };
        writeValue(block, CARDS, 'items[1].title', 'en', 'Services');
        writeValue(block, CARDS, 'items[1].title', 'de', 'Leistungen');
        expect(block.data.items[1].title).toEqual({ en: 'Services', de: 'Leistungen' });
        expect(readValue(block, CARDS, 'items[1].title', 'de')).toBe('Leistungen');
        expect(readValue(block, CARDS, 'items[1].title', 'de-x-easy')).toBeNull();
        expect(readValue(block, CARDS, 'items[1].title', 'de-x-easy', { fallback: true })).toBe('Leistungen');
    });

    it('removesEmptyValues', () => {
        const block = { type: 'cards', id: 'b1', data: { heading: { de: 'A' }, items: [{ link: '/x/' }] } };
        writeValue(block, CARDS, 'heading', 'de', '  ');
        writeValue(block, CARDS, 'items[0].link', 'de', '');
        expect(block.data.heading).toBeUndefined();
        expect(block.data.items[0].link).toBeUndefined();
    });

    it('createsBlocksWithUniqueIdsAndOneListItem', () => {
        const blocks = [{ id: 'b1' }, { id: 'b3' }];
        expect(uniqueId(blocks)).toBe('b4');
        expect(newBlock(CARDS, blocks)).toEqual({ type: 'cards', id: 'b4', data: { items: [{}] } });
    });

    it('givesANewBlockTheInitialValuesOfItsFields', () => {
        // a new events block shows the calendar; one made before keeps its empty source (its own list)
        const events = { type: 'events', fields: { source: { kind: 'choice', choices: ['calendar', 'own'], default: 'own', initial: 'calendar' }, events: { kind: 'list' } } };
        expect(newBlock(events, [])).toEqual({ type: 'events', id: 'b1', data: { source: 'calendar' } });
    });

    it('movesBlocksWithinBounds', () => {
        const blocks = [{ id: 'a' }, { id: 'b' }, { id: 'c' }];
        expect(moveBlock(blocks, 0, -1)).toBe(false);
        expect(moveBlock(blocks, 0, 1)).toBe(true);
        expect(blocks.map(block => block.id)).toEqual(['b', 'a', 'c']);
    });

    it('movesBlocksToADropPosition', () => {
        const blocks = [{ id: 'a' }, { id: 'b' }, { id: 'c' }, { id: 'd' }];
        expect(moveBlockTo(blocks, 1, 1)).toBe(false);
        expect(moveBlockTo(blocks, 1, 2)).toBe(false);
        expect(moveBlockTo(blocks, 0, 4)).toBe(true);
        expect(blocks.map(block => block.id)).toEqual(['b', 'c', 'd', 'a']);
        expect(moveBlockTo(blocks, 3, 0)).toBe(true);
        expect(blocks.map(block => block.id)).toEqual(['a', 'b', 'c', 'd']);
        expect(moveBlockTo(blocks, 0, 2)).toBe(true);
        expect(blocks.map(block => block.id)).toEqual(['b', 'a', 'c', 'd']);
    });

    it('notesMapsOfAnOldAddress', () => {
        const map = { type: 'map', id: 'm', data: { address: 'Neue Straße 2', map: 'x', mapAddress: 'Alte Straße 1' } };
        expect(blockNotices(map, {}, 'de')).toEqual(['mapOutdated']);
        map.data.mapAddress = 'Neue Straße 2';
        expect(blockNotices(map, {}, 'de')).toEqual([]);
        // videos without subtitles: the accessibility check of the server (AccessibilityCheckTest)
        const video = { type: 'video', id: 'v', data: { video: 'v1' } };
        expect(blockNotices(video, { type: 'video', fields: {} }, 'en')).toEqual([]);
    });

    it('notesImagesWithoutAltTextLikeTheWebsitePicksIt', () => {
        const IMAGE = { type: 'image', fields: { image: { kind: 'media' }, alt: { kind: 'text', translatable: true } } };
        const media = [{ id: 'm1', altTexts: { de: 'Wartezimmer' } }, { id: 'm2', altTexts: {} }];
        expect(blockNotices({ type: 'image', data: { image: 'm1' } }, IMAGE, 'de', media)).toEqual([]);
        // easy language falls back to its language
        expect(blockNotices({ type: 'image', data: { image: 'm1' } }, IMAGE, 'de-x-easy', media)).toEqual([]);
        expect(blockNotices({ type: 'image', data: { image: 'm1' } }, IMAGE, 'en', media)).toEqual(['imageWithoutAlt']);
        expect(blockNotices({ type: 'image', data: { image: 'm2', alt: { en: 'Room' } } }, IMAGE, 'en', media)).toEqual([]);
        expect(blockNotices({ type: 'image', data: {} }, IMAGE, 'de', media)).toEqual([]);
        // decorative: no description needed; unknown medium: not shown on the website, no note
        expect(blockNotices({ type: 'image', data: { image: 'm2', decorative: true } }, IMAGE, 'de', media)).toEqual([]);
        expect(blockNotices({ type: 'image', data: { image: 'gibt-es-nicht' } }, IMAGE, 'de', media)).toEqual([]);

        const GALLERY = { type: 'gallery', fields: { images: { kind: 'list', fields: {
            image: { kind: 'media' }, alt: { kind: 'text', translatable: true } } } } };
        expect(blockNotices({ type: 'gallery', data: { images: [{ image: 'm1' }, { image: 'm2' }] } }, GALLERY, 'de', media))
            .toEqual(['imageWithoutAlt']);
        // no alt field in the component (e.g. a video poster): no note
        const VIDEO = { type: 'video', fields: { poster: { kind: 'media' } } };
        expect(blockNotices({ type: 'video', data: { poster: 'm2' } }, VIDEO, 'de', media)).toEqual([]);
    });
});
