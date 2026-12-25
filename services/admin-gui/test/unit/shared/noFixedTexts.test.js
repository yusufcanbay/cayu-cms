import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { expect, it } from 'vitest';

const SRC = new URL('../../../src', import.meta.url).pathname;
/** The texts themselves, and code of others. */
const LEFT_OUT = [join(SRC, 'lang'), join(SRC, 'libs')];

/** Quotation marks of a language, or a German key or date pattern: they belong into the texts (src/lang). */
const FIXED = /[„“”]|Strg|JJJJ/;
/** A line of a comment: there everything may stand. */
const COMMENT = /^\s*(\*|\/\/|\/\*)/;

const scripts = (folder) => readdirSync(folder, { withFileTypes: true }).flatMap(entry => {
    const path = join(folder, entry.name);
    if (LEFT_OUT.includes(path)) {
        return [];
    }
    return entry.isDirectory() ? scripts(path) : [path].filter(file => file.endsWith('.js'));
});

it('writesNoQuotationMarksOrKeysOfOneLanguageIntoTheCode', () => {
    const files = scripts(SRC);
    expect(files.length).toBeGreaterThan(0);
    const found = files.flatMap(file => readFileSync(file, 'utf8').split('\n')
        .filter(line => FIXED.test(line) && !COMMENT.test(line)).map(line => `${file.slice(SRC.length)}: ${line.trim()}`));
    expect(found).toEqual([]);
});
