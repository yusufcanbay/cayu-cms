import { describe, expect, it } from 'vitest';
import { addEntry, canIndent, canMove, groupAt, indent, mainOf, moveEntry, moveGroupBefore, outdent, removeEntry } from '../../src/domains/menu/control/MenuModel.js';

/** "A" = main entry, "-a" = sub entry */
const menu = (...names) => names.map(name => ({ name: name.replace('-', ''), sub: name.startsWith('-') }));
const names = (list) => list.map(entry => (entry.sub ? '-' : '') + entry.name);

describe('MenuModel', () => {
    it('findsTheGroupOfAMainEntry', () => {
        const list = menu('A', '-a1', '-a2', 'B');
        expect(groupAt(list, 0)).toEqual([0, 3]);
        expect(groupAt(list, 2)).toEqual([0, 3]);
        expect(groupAt(list, 3)).toEqual([3, 4]);
        expect(mainOf(list, 2)).toBe(0);
    });

    it('dragsAMainEntryWithItsSubEntriesInFrontOfAnother', () => {
        const forward = menu('A', '-a1', 'B', '-b1', 'C');
        expect(moveGroupBefore(forward, 0, 4)).toBe(2);
        expect(names(forward)).toEqual(['B', '-b1', 'A', '-a1', 'C']);

        const back = menu('A', 'B', '-b1', 'C');
        expect(moveGroupBefore(back, 3, 1)).toBe(1);
        expect(names(back)).toEqual(['A', 'C', 'B', '-b1']);

        const toEnd = menu('A', '-a1', 'B');
        expect(moveGroupBefore(toEnd, 0, null)).toBe(1);
        expect(names(toEnd)).toEqual(['B', 'A', '-a1']);
    });

    it('doesNotDragToTheSamePlaceOrBetweenSubEntries', () => {
        const list = menu('A', '-a1', 'B', 'C');
        expect(moveGroupBefore(list, 0, 0)).toBe(-1);
        expect(moveGroupBefore(list, 0, 2)).toBe(-1);
        expect(moveGroupBefore(list, 3, null)).toBe(-1);
        expect(moveGroupBefore(list, 2, 1)).toBe(-1);
        expect(moveGroupBefore(list, 1, 3)).toBe(-1);
        expect(names(list)).toEqual(['A', '-a1', 'B', 'C']);
    });

    it('movesAMainEntryWithItsSubEntries', () => {
        const list = menu('A', '-a1', '-a2', 'B', '-b1', 'C');
        expect(moveEntry(list, 0, 1)).toBe(true);
        expect(names(list)).toEqual(['B', '-b1', 'A', '-a1', '-a2', 'C']);
        expect(moveEntry(list, 2, -1)).toBe(true);
        expect(names(list)).toEqual(['A', '-a1', '-a2', 'B', '-b1', 'C']);
        expect(canMove(list, 0, -1)).toBe(false);
        expect(canMove(list, 5, 1)).toBe(false);
    });

    it('movesASubEntryOnlyAmongItsSiblings', () => {
        const list = menu('A', '-a1', '-a2', 'B');
        expect(canMove(list, 1, -1)).toBe(false);
        expect(canMove(list, 2, 1)).toBe(false);
        expect(moveEntry(list, 1, 1)).toBe(true);
        expect(names(list)).toEqual(['A', '-a2', '-a1', 'B']);
    });

    it('indentsOnlyMainEntriesWithoutSubEntries', () => {
        const list = menu('A', 'B', '-b1', 'C');
        expect(canIndent(list, 0)).toBe(false);
        expect(canIndent(list, 1)).toBe(false);
        expect(indent(list, 3)).toBe(true);
        expect(names(list)).toEqual(['A', 'B', '-b1', '-C']);
    });

    it('outdentsBehindTheGroup', () => {
        const list = menu('A', '-a1', '-a2', '-a3', 'B');
        expect(outdent(list, 1)).toBe(true);
        expect(names(list)).toEqual(['A', '-a2', '-a3', 'a1', 'B']);
        expect(outdent(list, 0)).toBe(false);
    });

    it('keepsSubEntriesWhenTheirMainEntryIsRemoved', () => {
        const list = menu('A', '-a1', '-a2', 'B');
        removeEntry(list, 0);
        expect(names(list)).toEqual(['a1', 'a2', 'B']);
    });

    it('addsSubEntriesAtTheEndOfTheGroup', () => {
        const list = menu('A', '-a1', 'B');
        expect(addEntry(list, { name: 'a2' }, 0)).toBe(2);
        expect(addEntry(list, { name: 'C' })).toBe(4);
        expect(names(list)).toEqual(['A', '-a1', '-a2', 'B', 'C']);
    });
});
