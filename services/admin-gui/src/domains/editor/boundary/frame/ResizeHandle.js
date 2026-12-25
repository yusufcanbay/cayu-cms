/*
 * Handle to drag an element wider or narrower in the editor preview — for any element a template marks with
 * {edit.resize('<option>')}. The width is a number option in steps (e.g. imageWidth 20–70 %, step 5) as a share of the
 * block's content width; the handle snaps to the steps. While dragging, the block's class ending in --w<value> is
 * swapped, so the theme shows the new width at once; letting go saves the option.
 *
 * Keyboard and screen readers: the handle is a slider (Tab, arrow keys, Home/End). The side panel has a slider too.
 * Its place is computed, so it is the one thing set as style (CSS variables) — like the toolbars.
 */

import { KEYS_SAVE_DELAY } from './frameTiming.js';

const WIDTH_CLASS = /--w(\d+)$/;

/**
 * @param {Document} doc the preview document
 * @param {HTMLElement} block the element of the block (positioned, the handle goes in there)
 * @param {HTMLElement} target the element to resize (marked with data-cayu-resize)
 * @param {object} options { value, min, max, step, label, valueText(value), onCommit(value) }
 */
export function attachResize(doc, block, target, options) {
    const { min, max, step, label, valueText, onCommit } = options;
    const holder = [target, ...ancestors(target, block)].find(element => [...element.classList].some(name => WIDTH_CLASS.test(name)));
    if (!holder) {
        return null;
    }
    const base = widthClassBase(holder);
    let value = options.value;
    let saved = value;

    const handle = doc.createElement('span');
    handle.className = 'cayu-edit-resize';
    handle.tabIndex = 0;
    handle.setAttribute('role', 'slider');
    handle.setAttribute('aria-label', label);
    handle.setAttribute('aria-valuemin', String(min));
    handle.setAttribute('aria-valuemax', String(max));
    block.appendChild(handle);

    // the image on the right of the block grows to the left — its inner edge carries the handle
    const onRight = () => {
        const box = target.getBoundingClientRect();
        const area = block.getBoundingClientRect();
        return box.left + box.width / 2 > area.left + area.width / 2;
    };
    const place = () => {
        const box = target.getBoundingClientRect();
        const area = block.getBoundingClientRect();
        const left = (onRight() ? box.left : box.right) - area.left;
        handle.style.setProperty('--cayu-resize-x', `${left}px`);
        handle.style.setProperty('--cayu-resize-y', `${box.top - area.top + box.height / 2}px`);
    };
    const show = (next) => {
        const snapped = Math.min(max, Math.max(min, Math.round(next / step) * step));
        if (snapped === value) {
            return;
        }
        holder.classList.remove(`${base}${value}`);
        holder.classList.add(`${base}${snapped}`);
        value = snapped;
        update();
        place();
    };
    const update = () => {
        handle.setAttribute('aria-valuenow', String(value));
        handle.setAttribute('aria-valuetext', valueText(value));
        handle.dataset.value = valueText(value);
    };
    const commit = () => {
        if (value !== saved) {
            saved = value;
            onCommit(value);
        }
    };
    update();
    place();
    const observer = new doc.defaultView.ResizeObserver(place);
    observer.observe(target);
    observer.observe(block);

    handle.addEventListener('pointerdown', (event) => {
        event.preventDefault();
        event.stopPropagation();
        handle.setPointerCapture(event.pointerId);
        handle.classList.add('cayu-edit-resize--dragging');
        const box = target.getBoundingClientRect();
        // the outer edge of the element stays where it is
        const fixed = onRight() ? box.right : box.left;
        const width = contentWidth(doc, target);
        const move = (event) => {
            const pixels = Math.abs(fixed - event.clientX);
            show(pixels / width * 100);
        };
        const end = () => {
            handle.removeEventListener('pointermove', move);
            handle.classList.remove('cayu-edit-resize--dragging');
            commit();
        };
        handle.addEventListener('pointermove', move);
        handle.addEventListener('pointerup', end, { once: true });
        handle.addEventListener('pointercancel', end, { once: true });
    });
    // a click on the handle must not open the image chooser below it
    handle.addEventListener('click', (event) => event.stopPropagation());

    let timer = null;
    handle.addEventListener('keydown', (event) => {
        const next = { ArrowRight: value + step, ArrowUp: value + step, ArrowLeft: value - step, ArrowDown: value - step,
            PageUp: value + 2 * step, PageDown: value - 2 * step, Home: min, End: max }[event.key];
        if (next === undefined) {
            return;
        }
        event.preventDefault();
        event.stopPropagation();
        show(next);
        // several key presses in a row are saved once
        clearTimeout(timer);
        timer = setTimeout(commit, KEYS_SAVE_DELAY);
    });
    handle.addEventListener('blur', () => {
        clearTimeout(timer);
        commit();
    });
    return handle;
}

function ancestors(element, until) {
    const list = [];
    let current = element.parentElement;
    while (current && current !== until.parentElement) {
        list.push(current);
        current = current.parentElement;
    }
    return list;
}

/** "cayu-text-image--w" of "cayu-text-image--w50". */
function widthClassBase(holder) {
    const name = [...holder.classList].find(candidate => WIDTH_CLASS.test(candidate));
    return name.replace(/\d+$/, '');
}

/** Width of the block's content (the container without its padding) — what the percentages refer to. */
function contentWidth(doc, target) {
    const container = target.closest('.cayu-container') ?? target.parentElement;
    const style = doc.defaultView.getComputedStyle(container);
    return container.clientWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight);
}
