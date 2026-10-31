/*
 * The main menu as the server keeps it: a flat list in order, a sub entry ({ sub: true }) belongs to the main entry
 * before it (one level). These helpers keep that shape when entries move — a main entry always moves with its sub
 * entries. All change the list in place and return whether something happened.
 */

/** [start, end) of the group around index: the main entry and its sub entries. */
export function groupAt(list, index) {
    let start = index;
    while (start > 0 && list[start].sub) {
        start--;
    }
    let end = start + 1;
    while (end < list.length && list[end].sub) {
        end++;
    }
    return [start, end];
}

export function hasSubEntries(list, index) {
    return !list[index].sub && list[index + 1]?.sub === true;
}

/** A sub entry moves among the sub entries of its main entry; a main entry moves with them past the next group. */
export function canMove(list, index, direction) {
    const entry = list[index];
    if (entry.sub) {
        return list[index + direction]?.sub === true;
    }
    return direction < 0 ? index > 0 : groupAt(list, index)[1] < list.length;
}

export function moveEntry(list, index, direction) {
    if (!canMove(list, index, direction)) {
        return false;
    }
    if (list[index].sub) {
        list.splice(index + direction, 0, list.splice(index, 1)[0]);
        return true;
    }
    const [start, end] = groupAt(list, index);
    const group = list.splice(start, end - start);
    const target = direction < 0 ? groupAt(list, start - 1)[0] : groupAt(list, start)[1];
    list.splice(target, 0, ...group);
    return true;
}

/**
 * A main entry (with its sub entries) moved in front of another main entry — `before` its index, null = to the end.
 * Returns the entry's new index, or -1 if nothing moved (a sub entry, or the same place).
 */
export function moveGroupBefore(list, index, before) {
    if (list[index]?.sub || (before != null && list[before]?.sub)) {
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

/** Becomes a sub entry of the main entry above — only a main entry without sub entries of its own (one level). */
export function canIndent(list, index) {
    return index > 0 && !list[index].sub && !hasSubEntries(list, index);
}

export function indent(list, index) {
    if (!canIndent(list, index)) {
        return false;
    }
    list[index].sub = true;
    // a button is a main entry
    list[index].button = false;
    return true;
}

/** A sub entry becomes a main entry right after its group (so the other sub entries stay where they are). */
export function outdent(list, index) {
    if (!list[index]?.sub) {
        return false;
    }
    const end = groupAt(list, index)[1];
    const [entry] = list.splice(index, 1);
    entry.sub = false;
    list.splice(end - 1, 0, entry);
    return true;
}

/** Removing a main entry keeps its sub entries, as main entries (like the server when the page is deleted). */
export function removeEntry(list, index) {
    if (!list[index].sub) {
        for (let position = index + 1; list[position]?.sub; position++) {
            list[position].sub = false;
        }
    }
    list.splice(index, 1);
}

/** Adds an entry: as a sub entry at the end of the group of the main entry at mainIndex, or at the end of the menu. */
export function addEntry(list, entry, mainIndex = null) {
    if (mainIndex == null || !list[mainIndex]) {
        list.push({ ...entry, sub: false });
        return list.length - 1;
    }
    const end = groupAt(list, mainIndex)[1];
    list.splice(end, 0, { ...entry, sub: true });
    return end;
}

/** Index of the main entry an entry belongs to (itself for a main entry). */
export function mainOf(list, index) {
    return groupAt(list, index)[0];
}

/** The list as the server takes it: labels without empty ones, a page or a link, sub only in the main menu. */
export function forSaving(menu, list) {
    return list.map(item => ({
        labels: Object.fromEntries(Object.entries(item.labels).filter(([, label]) => label?.trim())),
        pageId: item.pageId || null,
        url: item.pageId ? null : (item.url?.trim() || null),
        sub: menu === 'MAIN' && item.sub === true,
        icon: item.icon || null,
    }));
}
