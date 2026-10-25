import { describe, expect, it } from 'vitest';
import { blockNotices, fieldSchema, moveBlock, moveBlockTo, newBlock, parsePath, readValue, uniqueId, writeValue } from '../../src/domains/editor/control/EditorModel.js';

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

    it('movesBlocksWithinBounds', () => {
        const blocks = [{ id: 'a' }, { id: 'b' }, { id: 'c' }];
        expect(moveBlock(blocks, 0, -1)).toBe(false);
        expect(moveBlock(blocks, 0, 1)).toBe(true);
        expect(blocks.map(b => b.id)).toEqual(['b', 'a', 'c']);
    });

    it('movesBlocksToADropPosition', () => {
        const blocks = [{ id: 'a' }, { id: 'b' }, { id: 'c' }, { id: 'd' }];
        expect(moveBlockTo(blocks, 1, 1)).toBe(false);
        expect(moveBlockTo(blocks, 1, 2)).toBe(false);
        expect(moveBlockTo(blocks, 0, 4)).toBe(true);
        expect(blocks.map(b => b.id)).toEqual(['b', 'c', 'd', 'a']);
        expect(moveBlockTo(blocks, 3, 0)).toBe(true);
        expect(blocks.map(b => b.id)).toEqual(['a', 'b', 'c', 'd']);
        expect(moveBlockTo(blocks, 0, 2)).toBe(true);
        expect(blocks.map(b => b.id)).toEqual(['b', 'a', 'c', 'd']);
    });

    it('notesMapsOfAnOldAddressAndVideosWithoutSubtitles', () => {
        const map = { type: 'map', id: 'm', data: { address: 'Neue Straße 2', map: 'x', mapAddress: 'Alte Straße 1' } };
        expect(blockNotices(map, {}, 'de')).toEqual(['mapOutdated']);
        map.data.mapAddress = 'Neue Straße 2';
        expect(blockNotices(map, {}, 'de')).toEqual([]);

        const VIDEO = { type: 'video', fields: { video: { kind: 'media' }, captions: { kind: 'media', translatable: true } } };
        const video = { type: 'video', id: 'v', data: { video: 'v1', captions: { de: 'c1' } } };
        expect(blockNotices(video, VIDEO, 'de')).toEqual([]);
        expect(blockNotices(video, VIDEO, 'de-x-easy')).toEqual([]);
        expect(blockNotices(video, VIDEO, 'en')).toEqual(['videoWithoutCaptions']);
    });
});
