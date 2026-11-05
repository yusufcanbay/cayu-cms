import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import de from '../../src/lang/de.js';
import en from '../../src/lang/en.js';

/*
 * Every error code the server sends has a text in both languages — otherwise the admin can only say "that did not work".
 * Codes are found two ways: written directly into ApiErrors.…("code") / new ErrorDto("code"), and any text in the Java
 * code that looks like a code of a known area ("design.invalidColor" in a constant, "mail.authFailed" in an enum).
 */
const JAVA = join(import.meta.dirname, '../../../core/src/main/java');
// "code" right after ApiErrors.x( or new ErrorDto( — ApiErrors.badRequest("page.slugTaken") ✓, badRequest(CODE) ✗
const CALLED = /(?:ApiErrors\.\w+\(\s*|new ErrorDto\(\s*)"([a-zA-Z.]+)"/g;
// any "area.name" text — "design.invalidColor" ✓, "mail.authFailed" ✓, "Design" ✗, "a b.c" ✗
const DOTTED = /"([a-z][a-zA-Z]*)\.([a-zA-Z.]+)"/g;
// file names that look like codes: "design.css" ✓ (no code), "design.invalidColor" ✗
const FILE_NAME = /\.(css|json|html|js)$/;
/** WebhookTarget's codes reach the AI settings renamed (AiService, AiSettingsService: form.webhook… → ai.address…). */
const RENAMED = { from: 'form.webhook', to: 'ai.address', file: 'WebhookTarget.java' };

function javaFiles(dir) {
    return readdirSync(dir).flatMap((name) => {
        const path = join(dir, name);
        return statSync(path).isDirectory() ? javaFiles(path) : path.endsWith('.java') ? [path] : [];
    });
}

function serverCodes() {
    const areas = new Set(Object.keys(de.errors));
    const codes = new Set();
    for (const file of javaFiles(JAVA)) {
        const source = readFileSync(file, 'utf8');
        for (const match of source.matchAll(CALLED)) {
            codes.add(match[1]);
        }
        for (const match of source.matchAll(DOTTED)) {
            const code = `${match[1]}.${match[2]}`;
            if (areas.has(match[1]) && !FILE_NAME.test(code) && code !== RENAMED.from && code !== RENAMED.to) {
                codes.add(code);
                if (file.endsWith(RENAMED.file) && code.startsWith(RENAMED.from)) {
                    codes.add(code.replace(RENAMED.from, RENAMED.to));
                }
            }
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
        // from a constant, an enum and the renamed webhook codes
        expect(codes).toContain('design.invalidColor');
        expect(codes).toContain('mail.authFailed');
        expect(codes).toContain('ai.addressPrivate');
    });

    it.each([['de', de], ['en', en]])('everyServerErrorHasATextIn %s', (code, lang) => {
        expect(codes.filter(code => !text(lang, code))).toEqual([]);
    });
});
