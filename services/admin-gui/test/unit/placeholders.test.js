import { describe, expect, it } from 'vitest';
import de from '../../src/lang/de.js';
import en from '../../src/lang/en.js';

/*
 * Values go into a text as {{name}} (lit-translate) — a single {name} stays as it is and shows on the screen
 * ("Name ({language})"). Only texts that show such a placeholder to people on purpose may have one.
 */
const SHOWN_AS_IS = ['{organisation}'];
// "{", a word, "}" — not part of "{{word}}": "{language}" ✓ (found), "{{language}}" ✗
const SINGLE = /(?<!\{)\{(\w+)\}(?!\})/g;

function texts(node, path = '') {
    if (typeof node === 'string') {
        return [[path, node]];
    }
    return Object.entries(node ?? {}).flatMap(([key, value]) => texts(value, path ? `${path}.${key}` : key));
}

describe('placeholders', () => {
    for (const [name, language] of Object.entries({ de, en })) {
        it(`are filled in in ${name}`, () => {
            const single = texts(language).flatMap(([path, text]) => [...text.matchAll(SINGLE)]
                .map(match => match[0]).filter(found => !SHOWN_AS_IS.includes(found)).map(found => `${path}: ${found}`));
            expect(single).toEqual([]);
        });
    }
});
