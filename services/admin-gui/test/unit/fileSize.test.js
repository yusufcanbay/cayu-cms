import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { describe, expect, it } from 'vitest';

/** Most lines of a file in src/ (project_md/admin-gui-umbau.md); texts and libraries are not code to split. */
const MAX_LINES = 400;
const SRC = join(import.meta.dirname, '../../src');
const NOT_CHECKED = ['libs', 'lang'];

/**
 * The files longer today, with their length when the rule came: they may only become shorter, and leave the list
 * once split. At the end of the rebuild the list is empty.
 */
const LONGER_FOR_NOW = {
    'domains/editor/boundary/EditorPage.js': 1244,
    'domains/editor/control/FrameEditor.js': 1045,
    'domains/forms/boundary/FormBuilderPage.js': 792,
    'domains/design/boundary/DesignPage.js': 408,
    'domains/editor/boundary/BlockPanel.js': 505,
};

const files = (dir) => readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) {
        if (NOT_CHECKED.includes(relative(SRC, path))) {
            return [];
        }
        return files(path);
    }
    if (name.endsWith('.js')) {
        return [relative(SRC, path)];
    }
    return [];
});

/** Counted like wc -l and the editor: the line break at the end opens no line of its own. */
const lines = (file) => readFileSync(join(SRC, file), 'utf8').replace(/\n$/, '').split('\n').length;

describe('file size', () => {
    it('keepsEveryFileWithinTheLimitOrItsLengthOnTheList', () => {
        const tooLong = files(SRC).filter((file) => lines(file) > (LONGER_FOR_NOW[file] ?? MAX_LINES))
            .map((file) => `${file}: ${lines(file)} lines (most ${LONGER_FOR_NOW[file] ?? MAX_LINES})`);
        expect(tooLong).toEqual([]);
    });

    it('listsOnlyFilesThatAreStillTooLong', () => {
        const done = Object.keys(LONGER_FOR_NOW).filter((file) => lines(file) <= MAX_LINES);
        expect(done, 'within the limit now: remove from LONGER_FOR_NOW').toEqual([]);
    });
});
