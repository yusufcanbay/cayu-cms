import { icon } from '../../../../shared/icons.js';

/*
 * Moving the main entries of the main menu in the editor preview, like tiles: drag an entry to another place (a line
 * shows where it lands), or use its arrow buttons (keyboard, screen readers). A short click still opens the page. The
 * entries carry their place in the stored menu (data-cayu-menu-entry, {edit.menuEntry}); the move is saved by the
 * editor — a main entry always moves with its sub entries. The entry moves in the preview at once: a second move right
 * after the first, before the preview is drawn anew, finds every entry where it is shown.
 */

// moving less than this is a click
const DRAG_START = 6;

/**
 * @param {Document} doc the preview document
 * @param {HTMLElement[]} entries the main entries in the order shown (li elements)
 * @param {object} options { vertical (menu at the side: up/down), label(key, values), onMove(entry, before, step) }
 *                 entry/before: the li elements, before null = to the end; step 0 when dragged
 */
export function attachMenuDrag(doc, entries, options) {
    const { vertical, label } = options;
    const onMove = (entry, before, step) => {
        moveShown(entry, before);
        options.onMove(entry, before, step);
    };

    entries.forEach((entry) => {
        const name = entry.querySelector('a')?.textContent.replace(/\s+/g, ' ').trim() ?? '';
        entry.classList.add('cayu-edit-menu-item');
        entry.querySelectorAll('a').forEach(link => { link.draggable = false; });

        const tools = doc.createElement('span');
        tools.className = 'cayu-edit-menu-item__tools';
        const grip = doc.createElement('span');
        grip.className = 'cayu-edit-menu-item__grip';
        grip.title = label('editor.menuMove.drag', { name });
        grip.appendChild(doc.importNode(icon('grip-vertical', 14), true));
        tools.appendChild(grip);
        for (const [step, iconName, key] of [[-1, vertical ? 'arrow-up' : 'arrow-left', vertical ? 'up' : 'left'],
            [1, vertical ? 'arrow-down' : 'arrow-right', vertical ? 'down' : 'right']]) {
            const button = doc.createElement('button');
            button.type = 'button';
            button.className = 'cayu-edit-menu-item__button';
            button.dataset.step = String(step);
            button.setAttribute('aria-label', label(`editor.menuMove.${key}`, { name }));
            button.title = button.getAttribute('aria-label');
            button.appendChild(doc.importNode(icon(iconName, 14), true));
            button.addEventListener('click', (event) => {
                event.preventDefault();
                event.stopPropagation();
                // in front of which entry a move by one lands — as the row is shown now
                const row = rowOf(entry);
                const at = row.indexOf(entry);
                const before = step < 0 ? row[at - 1] : (row[at + 2] ?? null);
                onMove(entry, before, step);
                // moving the element took the focus from its button
                button.focus();
            });
            tools.appendChild(button);
        }
        entry.prepend(tools);
        attachDrag(doc, entry, entries, vertical, onMove);
    });
    arrowsOf(entries[0]);
}

/** The entries of the row the entry stands in, in the order shown. */
function rowOf(entry) {
    return [...entry.parentElement.children].filter(element => element.hasAttribute('data-cayu-menu-entry'));
}

/** The entry shown at its new place (in front of before, else after the last of its row); the arrows at the ends of the row are off. */
function moveShown(entry, before) {
    const row = rowOf(entry);
    entry.parentElement.insertBefore(entry, before ?? row[row.length - 1].nextSibling);
    arrowsOf(entry);
}

/** The first entry cannot go further forward, the last not further back. */
function arrowsOf(entry) {
    const row = rowOf(entry);
    row.forEach((element, index) => element.querySelectorAll('.cayu-edit-menu-item__button').forEach((button) => {
        const step = Number(button.dataset.step);
        button.disabled = index + step < 0 || index + step >= row.length;
    }));
}

/** Dragging one entry: the entry under the pointer and its half say where it lands. */
function attachDrag(doc, entry, entries, vertical, onMove) {
    let dragging = false;
    entry.addEventListener('pointerdown', (press) => {
        // the label of the open page's entry is typed in; the buttons are buttons
        if (press.button !== 0 || press.target.closest('[contenteditable], button')) {
            return;
        }
        press.preventDefault();
        dragging = false;
        let drop = null;
        const move = (event) => {
            const distance = Math.hypot(event.clientX - press.clientX, event.clientY - press.clientY);
            if (!dragging && distance < DRAG_START) {
                return;
            }
            if (!dragging) {
                dragging = true;
                entry.setPointerCapture(press.pointerId);
                entry.classList.add('cayu-edit-menu-item--dragging');
            }
            drop?.target.classList.remove('cayu-edit-menu-item--drop-before', 'cayu-edit-menu-item--drop-after');
            drop = dropAt(entries, event, vertical);
            drop?.target.classList.add(drop.after ? 'cayu-edit-menu-item--drop-after' : 'cayu-edit-menu-item--drop-before');
        };
        const end = () => {
            entry.removeEventListener('pointermove', move);
            // only the click of this release is no click — a key pressed on an arrow right after it is one
            setTimeout(() => {
                dragging = false;
            });
            entry.classList.remove('cayu-edit-menu-item--dragging');
            drop?.target.classList.remove('cayu-edit-menu-item--drop-before', 'cayu-edit-menu-item--drop-after');
            if (dragging && drop && drop.target !== entry) {
                const row = rowOf(drop.target);
                const before = drop.after ? (row[row.indexOf(drop.target) + 1] ?? null) : drop.target;
                if (before !== entry) {
                    onMove(entry, before, 0);
                }
            }
        };
        entry.addEventListener('pointermove', move);
        entry.addEventListener('pointerup', end, { once: true });
        entry.addEventListener('pointercancel', end, { once: true });
    });
    // after a drag the click is no click: the page is not opened
    entry.addEventListener('click', (event) => {
        if (dragging) {
            dragging = false;
            event.preventDefault();
            event.stopImmediatePropagation();
        }
    }, true);
}

/** The entry nearest to the pointer along the menu, and whether the pointer is past its middle. */
function dropAt(entries, event, vertical) {
    let best = null;
    for (const target of entries) {
        const box = target.getBoundingClientRect();
        const middle = vertical ? box.top + box.height / 2 : box.left + box.width / 2;
        const distance = Math.abs((vertical ? event.clientY : event.clientX) - middle);
        if (!best || distance < best.distance) {
            best = { target, distance, after: (vertical ? event.clientY : event.clientX) > middle };
        }
    }
    return best;
}
