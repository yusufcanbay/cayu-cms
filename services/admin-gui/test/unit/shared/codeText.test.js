import { describe, expect, it } from 'vitest';
import { INDENT, indented, lineNumbers, lineStart } from '../../../src/shared/utils/codeText.js';

const TEXT = 'a {\n    color: red;\n}';

describe('lineNumbers', () => {
    it('one number per line, also for an empty text', () => {
        expect(lineNumbers(TEXT)).toBe('1\n2\n3');
        expect(lineNumbers('')).toBe('1');
    });
});

describe('lineStart', () => {
    it('finds each line, clamps before the first and after the last', () => {
        expect(lineStart(TEXT, 1)).toBe(0);
        expect(lineStart(TEXT, 2)).toBe('a {\n'.length);
        expect(lineStart(TEXT, 3)).toBe('a {\n    color: red;\n'.length);
        // one beyond the last: still the start of the last
        expect(lineStart(TEXT, 4)).toBe(lineStart(TEXT, 3));
        expect(lineStart(TEXT, 0)).toBe(0);
    });
});

describe('indented', () => {
    it('Tab without a selection over lines puts four spaces at the cursor, replacing a selection in the line', () => {
        expect(indented('ab', 1, 1, false)).toEqual({ text: `a${INDENT}b`, start: 1 + INDENT.length, end: 1 + INDENT.length });
        expect(indented('abc', 1, 2, false)).toEqual({ text: `a${INDENT}c`, start: 1 + INDENT.length, end: 1 + INDENT.length });
    });

    it('Tab over lines indents every line it touches and keeps them selected', () => {
        const text = 'a\nb\nc';
        const result = indented(text, 0, 3, false);
        expect(result.text).toBe(`${INDENT}a\n${INDENT}b\nc`);
        expect(result.text.slice(result.start, result.end)).toBe(`a\n${INDENT}b`);
    });

    it('Shift+Tab takes at most four spaces from each line, fewer where there are fewer', () => {
        const fiveSpaces = `${INDENT} `;
        const text = `${fiveSpaces}a\n  b\nc`;
        expect(indented(text, 0, text.length, true).text).toBe(' a\nb\nc');
        // the cursor in the line moves back with it, never before the line's start
        expect(indented(`${INDENT}x`, INDENT.length + 1, INDENT.length + 1, true)).toEqual({ text: 'x', start: 1, end: 1 });
        expect(indented('  x', 1, 1, true)).toEqual({ text: 'x', start: 0, end: 0 });
    });
});
