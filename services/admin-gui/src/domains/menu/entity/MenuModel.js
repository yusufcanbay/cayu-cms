import { MENU } from '../../../shared/contracts.js';

/*
 * The main menu as the server keeps it: a flat list in order, each entry with its level — 0 = main entry, 1 = below the
 * main entry before it, 2 = below the entry of level 1 before it (three levels, see MenuItemDto). An entry and the
 * entries below it form its branch; these helpers keep that shape when entries move — an entry always moves with its
 * branch. All change the list in place and return whether something happened.
 */

/** The deepest level: main entry, sub entry, and one more below. */
export const DEEPEST = 2;

export const levelOf = (entry) => entry?.level ?? 0;

/** End (exclusive) of the branch of the entry at index: the entry and all entries below it. */
export function branchEnd(list, index) {
    const level = levelOf(list[index]);
    let end = index + 1;
    while (end < list.length && levelOf(list[end]) > level) {
        end++;
    }
    return end;
}

/** [start, end) of the group around index: its main entry and everything below it. */
export function groupAt(list, index) {
    const start = mainOf(list, index);
    return [start, branchEnd(list, start)];
}

export function hasSubEntries(list, index) {
    return levelOf(list[index + 1]) > levelOf(list[index]);
}

/** Index of the entry the entry at index is below — -1 for a main entry. */
export function parentOf(list, index) {
    const level = levelOf(list[index]);
    for (let position = index - 1; position >= 0; position--) {
        if (levelOf(list[position]) < level) {
            return position;
        }
    }
    return -1;
}

/** Index of the main entry an entry belongs to (itself for a main entry). */
export function mainOf(list, index) {
    let position = index;
    while (position > 0 && levelOf(list[position]) > 0) {
        position--;
    }
    return position;
}

/** The entries directly below the one at index (their indices). */
export function childrenOf(list, index) {
    const children = [];
    const level = levelOf(list[index]);
    for (let position = index + 1; position < branchEnd(list, index); position++) {
        if (levelOf(list[position]) === level + 1) {
            children.push(position);
        }
    }
    return children;
}

/** The entry before at the same level under the same parent — -1 if it is the first one. */
function siblingBefore(list, index) {
    const level = levelOf(list[index]);
    for (let position = index - 1; position >= 0; position--) {
        const other = levelOf(list[position]);
        if (other === level) {
            return position;
        }
        if (other < level) {
            return -1;
        }
    }
    return -1;
}

/** How many levels the branch of the entry at index reaches below it (0 without entries below). */
function depthBelow(list, index) {
    const level = levelOf(list[index]);
    let deepest = level;
    for (let position = index + 1; position < branchEnd(list, index); position++) {
        deepest = Math.max(deepest, levelOf(list[position]));
    }
    return deepest - level;
}

/** An entry moves with its branch past the sibling before or after it — never out of its parent. */
export function canMove(list, index, direction) {
    if (direction < 0) {
        return siblingBefore(list, index) >= 0;
    }
    const end = branchEnd(list, index);
    return end < list.length && levelOf(list[end]) === levelOf(list[index]);
}

export function moveEntry(list, index, direction) {
    if (!canMove(list, index, direction)) {
        return false;
    }
    const end = branchEnd(list, index);
    const branch = list.splice(index, end - index);
    const target = direction < 0 ? siblingBefore([...list.slice(0, index), branch[0]], index) : branchEnd(list, index);
    list.splice(target, 0, ...branch);
    return true;
}

/**
 * A main entry (with its branch) moved in front of another main entry — `before` its index, null = to the end.
 * Returns the entry's new index, or -1 if nothing moved (not a main entry, or the same place).
 */
export function moveGroupBefore(list, index, before) {
    if (levelOf(list[index]) > 0 || (before != null && levelOf(list[before]) > 0)) {
        return -1;
    }
    const [start, end] = groupAt(list, index);
    if (before === start || before === end || (before == null && end === list.length)) {
        return -1;
    }
    const group = list.splice(start, end - start);
    const target = before == null ? list.length : before > start ? before - group.length : before;
    list.splice(target, 0, ...group);
    return target;
}

/**
 * An entry (with its branch) moved in front of a sibling — `before` the sibling's index, null = after the last sibling.
 * Main entries move among main entries, sub entries among the entries of their parent (the tabs of a section).
 * Returns the entry's new index, or -1 if nothing moved (no sibling, or the same place).
 */
export function moveBranchBefore(list, index, before) {
    if (levelOf(list[index]) === 0) {
        return moveGroupBefore(list, index, before);
    }
    const parent = parentOf(list, index);
    const end = branchEnd(list, index);
    if (before != null && (parentOf(list, before) !== parent || levelOf(list[before]) !== levelOf(list[index]))) {
        return -1;
    }
    const lastEnd = branchEnd(list, parent);
    if (before === index || before === end || (before == null && end === lastEnd)) {
        return -1;
    }
    const branch = list.splice(index, end - index);
    const goal = before == null ? lastEnd : before;
    const target = goal > index ? goal - branch.length : goal;
    list.splice(target, 0, ...branch);
    return target;
}

/**
 * Where each entry stands after the move of {@link moveBranchBefore}: the new place for every old one (index = old place) — the preview,
 * which names the entries by their place, is numbered anew with it before it is drawn again. Null when nothing moved.
 */
export function placesAfterMove(list, index, before) {
    const places = list.map((entry, place) => ({ level: entry.level, place }));
    if (moveBranchBefore(places, index, before) < 0) {
        return null;
    }
    const after = new Array(places.length);
    places.forEach((entry, place) => {
        after[entry.place] = place;
    });
    return after;
}

/** Goes below the entry before it at the same level, with its branch — as long as it stays within three levels. */
export function canIndent(list, index) {
    return siblingBefore(list, index) >= 0 && levelOf(list[index]) + 1 + depthBelow(list, index) <= DEEPEST;
}

/** Index of the entry an indent would put the one at index below (-1 if it cannot be indented). */
export function indentTarget(list, index) {
    return canIndent(list, index) ? siblingBefore(list, index) : -1;
}

export function indent(list, index) {
    if (!canIndent(list, index)) {
        return false;
    }
    const end = branchEnd(list, index);
    for (let position = index; position < end; position++) {
        list[position].level = levelOf(list[position]) + 1;
    }
    // a button is a main entry
    list[index].button = false;
    return true;
}

/** An entry goes up one level, with its branch, right after the branch of its parent (its siblings stay there). */
export function outdent(list, index) {
    const parent = parentOf(list, index);
    if (parent < 0) {
        return false;
    }
    const parentEnd = branchEnd(list, parent);
    const branch = list.splice(index, branchEnd(list, index) - index);
    branch.forEach(entry => { entry.level = levelOf(entry) - 1; });
    list.splice(parentEnd - branch.length, 0, ...branch);
    return true;
}

/** Removing an entry keeps its branch, one level up (like the server when the page is deleted). */
export function removeEntry(list, index) {
    const end = branchEnd(list, index);
    for (let position = index + 1; position < end; position++) {
        list[position].level = levelOf(list[position]) - 1;
    }
    list.splice(index, 1);
}

/** Whether an entry may get entries below it: not on the deepest level. */
export const canHaveSubEntries = (list, index) => levelOf(list[index]) < DEEPEST;

/** Adds an entry: below the entry at parentIndex at the end of its branch, or at the end of the menu as a main entry. */
export function addEntry(list, entry, parentIndex = null) {
    if (parentIndex == null || !list[parentIndex] || !canHaveSubEntries(list, parentIndex)) {
        list.push({ ...entry, level: 0 });
        return list.length - 1;
    }
    const end = branchEnd(list, parentIndex);
    list.splice(end, 0, { ...entry, level: levelOf(list[parentIndex]) + 1 });
    return end;
}

/** The list as the server takes it: labels without empty ones, a page or a link, levels only in the main menu. */
export function forSaving(menu, list) {
    return list.map(item => ({
        labels: Object.fromEntries(Object.entries(item.labels).filter(([, label]) => label?.trim())),
        pageId: item.pageId || null,
        url: item.pageId ? null : (item.url?.trim() || null),
        level: menu === MENU.MAIN ? levelOf(item) : 0,
        icon: item.icon || null,
        button: menu === MENU.MAIN && levelOf(item) === 0 && item.button === true,
    }));
}
