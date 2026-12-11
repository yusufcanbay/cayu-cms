import { describe, expect, it } from 'vitest';
import { addEntry, branchEnd, canHaveSubEntries, canIndent, canMove, childrenOf, forSaving, groupAt, indent, mainOf, moveBranchBefore, moveEntry, moveGroupBefore,
    outdent, placesAfterMove, parentOf, removeEntry } from '../../src/domains/menu/entity/MenuModel.js';

/** "A" = main entry, "-a" = level 1, "--a" = level 2 */
const menu = (...names) => names.map(name => ({ name: name.replace(/^-+/, ''), level: name.match(/^-*/)[0].length }));
const names = (list) => list.map(entry => '-'.repeat(entry.level ?? 0) + entry.name);

describe('MenuModel', () => {
    it('findsTheBranchesAndTheirParents', () => {
        const list = menu('A', '-a1', '--a11', '-a2', 'B');
        expect(groupAt(list, 0)).toEqual([0, 4]);
        expect(groupAt(list, 2)).toEqual([0, 4]);
        expect(groupAt(list, 4)).toEqual([4, 5]);
        expect(branchEnd(list, 1)).toBe(3);
        expect(mainOf(list, 2)).toBe(0);
        expect(parentOf(list, 2)).toBe(1);
        expect(parentOf(list, 3)).toBe(0);
        expect(parentOf(list, 0)).toBe(-1);
        expect(childrenOf(list, 0)).toEqual([1, 3]);
        expect(canHaveSubEntries(list, 1)).toBe(true);
        expect(canHaveSubEntries(list, 2)).toBe(false);
    });

    it('dragsAMainEntryWithItsBranchInFrontOfAnother', () => {
        const forward = menu('A', '-a1', '--a11', 'B', '-b1', 'C');
        expect(moveGroupBefore(forward, 0, 5)).toBe(2);
        expect(names(forward)).toEqual(['B', '-b1', 'A', '-a1', '--a11', 'C']);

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

    it('movesAnEntryWithItsBranchPastItsSibling', () => {
        const list = menu('A', '-a1', '--a11', '-a2', 'B', '-b1', 'C');
        expect(moveEntry(list, 0, 1)).toBe(true);
        expect(names(list)).toEqual(['B', '-b1', 'A', '-a1', '--a11', '-a2', 'C']);
        expect(moveEntry(list, 2, -1)).toBe(true);
        expect(names(list)).toEqual(['A', '-a1', '--a11', '-a2', 'B', '-b1', 'C']);
        // a sub entry with its own entries below
        expect(moveEntry(list, 1, 1)).toBe(true);
        expect(names(list)).toEqual(['A', '-a2', '-a1', '--a11', 'B', '-b1', 'C']);
        expect(canMove(list, 0, -1)).toBe(false);
        expect(canMove(list, 6, 1)).toBe(false);
    });

    it('movesAnEntryOnlyAmongItsSiblings', () => {
        const list = menu('A', '-a1', '--a11', '--a12', '-a2', 'B');
        expect(canMove(list, 1, -1)).toBe(false);
        expect(canMove(list, 3, 1)).toBe(false);
        expect(canMove(list, 4, 1)).toBe(false);
        expect(moveEntry(list, 2, 1)).toBe(true);
        expect(names(list)).toEqual(['A', '-a1', '--a12', '--a11', '-a2', 'B']);
    });

    it('indentsWithTheBranchAsLongAsItStaysWithinThreeLevels', () => {
        const list = menu('A', 'B', '-b1', 'C', '-c1', '--c11');
        expect(canIndent(list, 0)).toBe(false);
        // B with b1 below A: two levels, fine
        expect(indent(list, 1)).toBe(true);
        expect(names(list)).toEqual(['A', '-B', '--b1', 'C', '-c1', '--c11']);
        // C reaches two levels down already: below A it would be four
        expect(canIndent(list, 3)).toBe(false);
        // b1 is the first below B: nothing before it to go below
        expect(canIndent(list, 2)).toBe(false);
    });

    it('outdentsBehindTheBranchOfItsParent', () => {
        const list = menu('A', '-a1', '--a11', '-a2', '-a3', 'B');
        expect(outdent(list, 1)).toBe(true);
        expect(names(list)).toEqual(['A', '-a2', '-a3', 'a1', '-a11', 'B']);
        expect(outdent(list, 0)).toBe(false);
    });

    it('keepsTheBranchOneLevelUpWhenAnEntryIsRemoved', () => {
        const list = menu('A', '-a1', '--a11', '-a2', 'B');
        removeEntry(list, 0);
        expect(names(list)).toEqual(['a1', '-a11', 'a2', 'B']);
    });

    it('addsBelowAnEntryAtTheEndOfItsBranch', () => {
        const list = menu('A', '-a1', '--a11', 'B');
        expect(addEntry(list, { name: 'a2' }, 0)).toBe(3);
        expect(addEntry(list, { name: 'a12' }, 1)).toBe(3);
        expect(addEntry(list, { name: 'C' })).toBe(6);
        expect(names(list)).toEqual(['A', '-a1', '--a11', '--a12', '-a2', 'B', 'C']);
        // nothing below the deepest level: then a main entry
        expect(addEntry(list, { name: 'D' }, 2)).toBe(7);
        expect(names(list).at(-1)).toBe('D');
    });

    it('savesLevelsAndTheButtonOnlyInTheMainMenu', () => {
        const list = [{ labels: { de: 'A', en: ' ' }, pageId: 'p1', level: 0, button: true }, { labels: { de: 'B' }, url: '/b/', level: 1, button: true }];
        expect(forSaving('MAIN', list)).toEqual([
            { labels: { de: 'A' }, pageId: 'p1', url: null, level: 0, icon: null, button: true },
            { labels: { de: 'B' }, pageId: null, url: '/b/', level: 1, icon: null, button: false }]);
        expect(forSaving('FOOTER', list).map(item => [item.level, item.button])).toEqual([[0, false], [0, false]]);
    });

    it('dragsASubEntryWithItsBranchAmongItsSiblingsOnly', () => {
        const list = menu('A', '-a1', '--a11', '-a2', '-a3', 'B', '-b1');
        // a1 (with a11) in front of a3
        expect(moveBranchBefore(list, 1, 4)).toBe(2);
        expect(names(list)).toEqual(['A', '-a2', '-a1', '--a11', '-a3', 'B', '-b1']);
        // to the end of its siblings
        expect(moveBranchBefore(list, 1, null)).toBe(4);
        expect(names(list)).toEqual(['A', '-a1', '--a11', '-a3', '-a2', 'B', '-b1']);
        // never out of its parent, never to the same place
        expect(moveBranchBefore(list, 1, 6)).toBe(-1);
        expect(moveBranchBefore(list, 1, 3)).toBe(-1);
        expect(moveBranchBefore(list, 4, null)).toBe(-1);
        expect(moveBranchBefore(list, 2, 3)).toBe(-1);
        // main entries as before
        expect(moveBranchBefore(list, 5, 0)).toBe(0);
        expect(names(list)).toEqual(['B', '-b1', 'A', '-a1', '--a11', '-a3', '-a2']);
    });

    it('saysWhereEveryEntryStandsAfterAMove', () => {
        const list = menu('A', '-a1', 'B', 'C', '-c1');
        // C with c1 in front of A: C 3→0, c1 4→1, A 0→2, a1 1→3, B 2→4
        expect(placesAfterMove(list, 3, 0)).toEqual([2, 3, 4, 0, 1]);
        // a tab to the end of its siblings: nothing else of the menu moves
        expect(placesAfterMove(menu('A', '-a1', '-a2', 'B'), 1, null)).toEqual([0, 2, 1, 3]);
        // the list itself stays as it was
        expect(names(list)).toEqual(['A', '-a1', 'B', 'C', '-c1']);
        expect(placesAfterMove(list, 0, 2)).toBeNull();
    });
});
