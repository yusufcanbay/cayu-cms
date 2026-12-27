import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { expect, it } from 'vitest';

const SRC = new URL('../../src', import.meta.url).pathname;
/** Code of others. */
const LEFT_OUT = join(SRC, 'libs');

const scripts = (folder) => readdirSync(folder, { withFileTypes: true }).flatMap(entry => {
    const path = join(folder, entry.name);
    if (path === LEFT_OUT) {
        return [];
    }
    return entry.isDirectory() ? scripts(path) : [path].filter(file => file.endsWith('.js'));
});

/** The start of a catch block, with the name of its error if it has one: "catch (err) {" ✓, "catch {" ✓, ".catch(() => null)" ✗. */
const CATCH_BLOCK = /\bcatch\s*(?:\((?<error>\w+)\)\s*)?\{/g;
/** A failed promise replaced without looking at the error: ".catch(() => null)" ✓, ".catch(err => show(err))" ✗. */
const CATCH_IGNORED = /\.catch\(\(\)\s*=>/g;
/** A comment: "// no number on a failure" ✓, "'https://example.org'" ✗. */
const COMMENT = /(^|[^:])\/\/|\/\*|^\s*\*/;

/** The text between the brace that ends at start and the one that closes it. */
function blockFrom(code, start) {
    let depth = 1;
    let end = start;
    while (depth > 0 && end < code.length) {
        if (code[end] === '{') {
            depth += 1;
        } else if (code[end] === '}') {
            depth -= 1;
        }
        end += 1;
    }
    return code.slice(start, end - 1);
}

const lineOf = (code, index) => code.slice(0, index).split('\n').length;

/** The line itself or the one above it says why. */
const explained = (code, line) => code.split('\n').slice(Math.max(0, line - 2), line).some(text => COMMENT.test(text));

const usesError = (block, error) => Boolean(error) && new RegExp(`\\b${error}\\b`).test(block);

/** The lines where an error disappears: neither used nor explained. */
function silentErrors(code) {
    const blocks = [...code.matchAll(CATCH_BLOCK)].filter(match => {
        const block = blockFrom(code, match.index + match[0].length);
        return !usesError(block, match.groups.error) && !COMMENT.test(block);
    });
    const ignored = [...code.matchAll(CATCH_IGNORED)].filter(match => !explained(code, lineOf(code, match.index)));
    return [...blocks, ...ignored].map(match => lineOf(code, match.index));
}

it('findsErrorsThatDisappear', () => {
    expect(silentErrors('try { a(); } catch { b(); }')).toEqual([1]);
    expect(silentErrors('try { a(); } catch (err) { b(); }')).toEqual([1]);
    expect(silentErrors('a();\nload().catch(() => null);')).toEqual([2]);
    expect(silentErrors('try { a(); } catch (err) { show(err); }')).toEqual([]);
    expect(silentErrors('try { a(); } catch {\n// no clipboard: selected instead\nb(); }')).toEqual([]);
    expect(silentErrors('// the list says what is wrong\nload().catch(() => null);')).toEqual([]);
});

/** An error is shown, handed on or explained — else a click does nothing and nobody knows why. */
it('swallowsNoErrorWithoutAReason', () => {
    const files = scripts(SRC);
    expect(files.length).toBeGreaterThan(0);
    const found = files.flatMap(file => silentErrors(readFileSync(file, 'utf8')).map(line => `${file.slice(SRC.length)}:${line}`));
    expect(found, 'use the error or say in a comment why it does not matter').toEqual([]);
});
