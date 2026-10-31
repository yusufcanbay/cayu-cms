import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import de from '../../src/lang/de.js';
import en from '../../src/lang/en.js';

/*
 * Every error code the server sends (ApiErrors.…("code") or new ErrorDto("code")) has a text in both languages —
 * otherwise the admin can only say "that did not work".
 */
const JAVA = join(import.meta.dirname, '../../../core/src/main/java');
const CODE = /(?:ApiErrors\.\w+\(\s*|new ErrorDto\(\s*)"([a-zA-Z.]+)"/g;

function javaFiles(dir) {
    return readdirSync(dir).flatMap((name) => {
        const path = join(dir, name);
        return statSync(path).isDirectory() ? javaFiles(path) : path.endsWith('.java') ? [path] : [];
    });
}

function serverCodes() {
    const codes = new Set();
    for (const file of javaFiles(JAVA)) {
        const source = readFileSync(file, 'utf8');
        for (const match of source.matchAll(CODE)) {
            codes.add(match[1]);
        }
    }
    return [...codes].sort();
}

function text(lang, code) {
    const value = code.split('.').reduce((node, key) => node?.[key], lang.errors);
    return typeof value === 'string' ? value : null;
}

describe('error texts', () => {
    const codes = serverCodes();

    it('findsTheServerCodes', () => {
        expect(codes).toContain('block.unknownField');
        expect(codes).toContain('versionConflict');
    });

    it.each([['de', de], ['en', en]])('everyServerErrorHasATextIn %s', (code, lang) => {
        expect(codes.filter(code => !text(lang, code))).toEqual([]);
    });
});
