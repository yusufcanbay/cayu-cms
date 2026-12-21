import { describe, expect, it } from 'vitest';
import reducer, { cssDiscarded, cssPreviewed, cssSwitchToggled, cssTyped, errorLine, isDirty } from '../../../src/domains/design/entity/CustomCssSlice.js';
import { openCustomCss, saveCustomCss } from '../../../src/domains/design/control/CustomCssRequests.js';

const SAVED = { css: 'a { color: red; }', active: true };
const SITE = { defaultLanguage: 'de' };
const PAGE = { id: 'p1', translations: { de: { slug: '' } } };

function opened() {
    return reducer(undefined, openCustomCss.fulfilled({ saved: SAVED, site: SITE, homeId: 'p1', pages: [PAGE] }, 'r1'));
}

describe('CustomCssSlice', () => {
    it('opened: the draft and the preview show what is saved, on the start page', () => {
        const state = opened();
        expect(state.draft).toEqual(SAVED);
        expect(state.shown).toBe(SAVED.css);
        expect(state.preview).toEqual({ pageId: 'p1', view: 'de' });
        expect(isDirty(state)).toBe(false);
    });

    it('typing changes the draft, the preview only when asked for', () => {
        const typed = reducer(opened(), cssTyped('b {}'));
        expect(isDirty(typed)).toBe(true);
        expect(typed.shown).toBe(SAVED.css);
        expect(reducer(typed, cssPreviewed()).shown).toBe('b {}');
    });

    it('the switch alone is a change too; discarding goes back to what is saved', () => {
        const switched = reducer(opened(), cssSwitchToggled(false));
        expect(isDirty(switched)).toBe(true);
        const typed = reducer(reducer(switched, cssTyped('b {}')), cssPreviewed());
        const back = reducer(typed, cssDiscarded());
        expect(back.draft).toEqual(SAVED);
        expect(back.shown).toBe(SAVED.css);
        expect(isDirty(back)).toBe(false);
    });

    it('saved: the answer of the server is the new saved state, with what it says', () => {
        const off = { css: 'b {}', active: false };
        const state = reducer(reducer(opened(), cssTyped('b {}\r\n')), saveCustomCss.fulfilled(off, 'r2'));
        expect(state.saved).toEqual(off);
        expect(isDirty(state)).toBe(false);
        expect(state.message).toBe('design.css.savedOff');
        expect(reducer(opened(), saveCustomCss.fulfilled(SAVED, 'r3')).message).toBe('design.css.savedOn');
    });

    it('errorLine: the line an error names, nothing for errors without one', () => {
        expect(errorLine({ code: 'customCss.forbidden', details: { line: '3', word: 'url(' } })).toBe(3);
        expect(errorLine({ code: 'customCss.tooLarge', details: { line: '0' } })).toBeNull();
        expect(errorLine({ code: 'errors.generic' })).toBeNull();
        expect(errorLine(null)).toBeNull();
    });
});
