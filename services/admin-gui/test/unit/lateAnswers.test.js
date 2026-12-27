import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { expect, it } from 'vitest';

const DOMAINS = new URL('../../src/domains', import.meta.url).pathname;

const slices = (folder) => readdirSync(folder, { withFileTypes: true }).flatMap(entry => {
    const path = join(folder, entry.name);
    return entry.isDirectory() ? slices(path) : [path].filter(file => /Slice\w*\.js$/.test(file));
});

/** The answer of a request that loads something: ".addCase(loadPages.fulfilled" ✓, ".addCase(savePage.fulfilled" ✗. */
const LOADED = /\.addCase\((?<request>load\w+)\.fulfilled/;
/** Only the newest answer, or the one of what is open, is taken: "meta.requestId === state.request" ✓, "isOpen(state, pageId)" ✓. */
const CHECKED = /requestId|isNewest|isOpen\(/;
/** Said in a comment why a late answer does no harm. */
const EXPLAINED = /\/\/ a late answer/;

/** The answers of a slice taken whatever was asked for since. */
function unchecked(code) {
    // each piece begins with its addCase and ends with the comment above the next one: that comment belongs to the next
    const pieces = code.split(/(?<!\/\/[^\n]*)(?=\n[ \t]*(?:\/\/[^\n]*\n[ \t]*)*\.addCase\()/);
    return pieces.filter(piece => LOADED.test(piece) && !CHECKED.test(piece) && !EXPLAINED.test(piece)).map(piece => piece.match(LOADED).groups.request);
}

it('findsAnswersTakenWithoutACheck', () => {
    const taken = '\n.addCase(loadA.fulfilled, (state, { payload }) => {\nstate.a = payload;\n})';
    expect(unchecked(taken)).toEqual(['loadA']);
    expect(unchecked(`\n// a late answer is the same${taken}`)).toEqual([]);
    expect(unchecked('\n.addCase(loadA.fulfilled, (state, { meta }) => {\nif (meta.requestId === state.request) {}\n})')).toEqual([]);
    expect(unchecked(`${taken}\n// a late answer is the same\n.addCase(loadB.fulfilled, b)`)).toEqual(['loadA']);
});

/** Two requests, the first answered last: without a check the older state (or that of another page) stays on the screen. */
it('takesOnlyTheNewestAnswer', () => {
    const files = slices(DOMAINS);
    expect(files.length).toBeGreaterThan(0);
    const found = files.flatMap(file => unchecked(readFileSync(file, 'utf8')).map(request => `${file.slice(DOMAINS.length)}: ${request}`));
    expect(found, 'compare meta.requestId, or say "// a late answer …" why it does no harm').toEqual([]);
});
