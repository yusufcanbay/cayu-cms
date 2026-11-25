import { addEntry, indent, moveEntry, outdent, removeEntry } from '../../menu/entity/MenuModel.js';

/*
 * A change of a menu in the panel beside the page, as plain data (an action of the store can carry it): what to do,
 * and at which entry (its index in the flat list of MenuModel).
 * { kind: 'label', index, view, text } | { kind: 'icon', index, name } | { kind: 'move', index, direction }
 * | { kind: 'indent', index } | { kind: 'outdent', index } | { kind: 'remove', index } | { kind: 'add', entry, parentIndex }
 */
export function applyMenuChange(items, change) {
    switch (change.kind) {
        case 'label':
            items[change.index].labels[change.view] = change.text;
            break;
        case 'icon':
            items[change.index].icon = change.name;
            break;
        case 'move':
            moveEntry(items, change.index, change.direction);
            break;
        case 'indent':
            indent(items, change.index);
            break;
        case 'outdent':
            outdent(items, change.index);
            break;
        case 'remove':
            removeEntry(items, change.index);
            break;
        case 'add':
            addEntry(items, change.entry, change.parentIndex);
            break;
    }
}
