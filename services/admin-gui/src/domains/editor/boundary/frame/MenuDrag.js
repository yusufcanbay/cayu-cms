import { icon } from '../../../../shared/icons.js';

/*
 * Moving the main entries of the main menu in the editor preview, like tiles: drag an entry to another place (a line
 * shows where it lands), or use its arrow buttons (keyboard, screen readers). A short click still opens the page. The
 * entries carry their place in the stored menu (data-cayu-menu-entry, {edit.menuEntry}); the move is saved by the
 * editor — a main entry always moves with its sub entries.
 */

// moving less than this is a click
const DRAG_START = 6;

/**
 * @param {Document} doc the preview document
 * @param {HTMLElement[]} entries the main entries in the order shown (li elements)
 * @param {object} options { vertical (menu at the side: up/down), label(key, values), onMove(from, before, byKey) }
 *                 from/before: places in the stored menu, before null = to the end
 */
export function attachMenuDrag(doc, entries, options) {
    const { vertical, label, onMove } = options;
    const position = (entry) => Number(entry.dataset.cayuMenuEntry);
    // in front of which entry a move by one lands
    const beforeOf = (index, step) => {
        if (step < 0) {
            return position(entries[index - 1]);
        }
        return entries[index + 2] ? position(entries[index + 2]) : null;
    };

    entries.forEach((entry, index) => {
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
            button.disabled = index + step < 0 || index + step >= entries.length;
            button.dataset.step = String(step);
            button.setAttribute('aria-label', label(`editor.menuMove.${key}`, { name }));
            button.title = button.getAttribute('aria-label');
            button.appendChild(doc.importNode(icon(iconName, 14), true));
            button.addEventListener('click', (event) => {
                event.preventDefault();
                event.stopPropagation();
                onMove(position(entry), beforeOf(index, step), step);
            });
            tools.appendChild(button);
        }
        entry.prepend(tools);
        attachDrag(doc, entry, entries, vertical, onMove);
    });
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
            entry.classList.remove('cayu-edit-menu-item--dragging');
            drop?.target.classList.remove('cayu-edit-menu-item--drop-before', 'cayu-edit-menu-item--drop-after');
            if (dragging && drop && drop.target !== entry) {
                const next = entries[entries.indexOf(drop.target) + 1];
                const before = drop.after ? (next ? Number(next.dataset.cayuMenuEntry) : null) : Number(drop.target.dataset.cayuMenuEntry);
                onMove(Number(entry.dataset.cayuMenuEntry), before, 0);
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
