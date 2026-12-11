// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { elementAt, focusPath } from '../../../src/domains/editor/boundary/frame/FocusPath.js';

const PREVIEW = '<header><nav><ul><li><button>Eins</button></li><li><button>Zwei</button></li></ul></nav></header><main><p>Text</p></main>';

function drawn() {
    const doc = document.implementation.createHTMLDocument('preview');
    doc.body.innerHTML = PREVIEW;
    return doc;
}

describe('where the keyboard was in the preview', () => {
    it('leads to the same control in a preview drawn anew', () => {
        const before = drawn();
        before.querySelectorAll('button')[1].focus();
        const after = drawn();
        expect(elementAt(after, focusPath(before)).textContent).toBe('Zwei');
    });

    it('is nothing when nothing has the focus', () => {
        expect(focusPath(drawn())).toBeNull();
    });

    it('leads nowhere when the new preview has no such place', () => {
        const before = drawn();
        before.querySelectorAll('button')[1].focus();
        const shorter = document.implementation.createHTMLDocument('preview');
        shorter.body.innerHTML = '<main></main>';
        expect(elementAt(shorter, focusPath(before))).toBeNull();
    });
});
