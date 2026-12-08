import { describe, expect, it } from 'vitest';

import { fromCalendar } from '../../../src/domains/editor/entity/EditorModel.js';

describe('EditorModel: events block (ticket #32)', () => {
    it('knowsWhenTheBlockShowsTheCalendar', () => {
        expect(fromCalendar({ type: 'events', data: { source: 'calendar' } })).toBe(true);
        // made before there was a calendar: no source, its own list
        expect(fromCalendar({ type: 'events', data: {} })).toBe(false);
        expect(fromCalendar({ type: 'events', data: { source: 'own' } })).toBe(false);
        expect(fromCalendar({ type: 'cards', data: { source: 'calendar' } })).toBe(false);
    });
});
