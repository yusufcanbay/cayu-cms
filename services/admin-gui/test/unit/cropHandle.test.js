import { describe, expect, it } from 'vitest';
import { dragged, sectionOf } from '../../src/domains/editor/boundary/frame/CropHandle.js';

describe('sectionOf', () => {
    it('is the shorter side smaller by the zoom — like the server', () => {
        expect(sectionOf(800, 600, { x: 50, y: 50, zoom: 200 })).toEqual({ left: 250, top: 150, side: 300 });
        expect(sectionOf(800, 600, { x: 0, y: 50, zoom: 200 })).toEqual({ left: 0, top: 150, side: 300 });
        expect(sectionOf(800, 600, { x: 100, y: 100, zoom: 100 })).toEqual({ left: 200, top: 0, side: 600 });
    });
});

describe('dragged', () => {
    const start = { x: 50, y: 50, zoom: 100 };

    it('follows the pointer: dragging to the right shows more of the left', () => {
        // 800 × 600 shown as a square of 300 px: 2 image pixels per screen pixel, 200 px overflow
        expect(dragged(800, 600, start, 50, 0, 300)).toEqual({ x: 0, y: 50, zoom: 100 });
        expect(dragged(800, 600, start, -25, 0, 300)).toEqual({ x: 75, y: 50, zoom: 100 });
    });

    it('does not move where nothing overflows', () => {
        expect(dragged(800, 600, start, 0, 40, 300)).toEqual(start);
    });

    it('stays within the image', () => {
        expect(dragged(800, 600, start, 1000, 0, 300).x).toBe(0);
        expect(dragged(800, 600, start, -1000, 0, 300).x).toBe(100);
    });
});
