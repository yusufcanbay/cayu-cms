/*
 * Choosing the section of an image in the editor preview — for any image a template marks with
 * {edit.crop(list, index, 'image', image.full)} (e.g. the round photos of the team). Dragging the image moves the
 * section, a slider below it zooms; a short click still opens the image chooser. While it changes, the section is drawn
 * from the whole image right into the <img>, so the theme shows it as the website will; letting go saves x, y and zoom
 * (fields <image>CropX, <image>CropY, <image>CropZoom). The website gets the section as a file of its own, made by the
 * server from the original — which stays as it is.
 *
 * Keyboard: on the focused image the arrow keys move the section, + and − zoom (Enter still chooses another image).
 * Like the resize handle, the slider's place is computed, so it is set as style (CSS variables).
 */

import { KEYS_SAVE_DELAY } from './frameTiming.js';

export const CENTER = 50;
export const MIN_ZOOM = 100;
export const MAX_ZOOM = 400;
const ZOOM_STEP = 10;
const KEY_STEP = 2;
// moving less than this is a click
const DRAG_START = 4;
// what the editor draws while dragging — the server makes the website's file
const DRAWN_SIDE = 480;

/**
 * Where the section of an image (width × height) lies, in pixels of the image: x, y 0–100 = which part of the
 * overflow shows (50 = the middle), zoom 100–400 = how much smaller than the shorter side the square is.
 * Same arithmetic as ImageCrops.section on the server.
 */
export function sectionOf(width, height, { x: cropX, y: cropY, zoom }) {
    const side = Math.max(1, Math.round(Math.min(width, height) * 100 / zoom));
    return {
        left: Math.round((width - side) * cropX / 100),
        top: Math.round((height - side) * cropY / 100),
        side,
    };
}

/** The values after dragging by dx, dy pixels on a shown square of `shown` pixels — the image follows the pointer. */
export function dragged(width, height, start, dx, dy, shown) {
    const side = Math.min(width, height) * 100 / start.zoom;
    const perPixel = side / shown;
    const move = (value, delta, overflow) => overflow <= 0 ? value : clamp(value - delta * perPixel / overflow * 100, 0, 100);
    return { ...start, x: Math.round(move(start.x, dx, width - side)), y: Math.round(move(start.y, dy, height - side)) };
}

function clamp(value, min, max) {
    return Math.min(max, Math.max(min, value));
}

/**
 * @param {Document} doc the preview document
 * @param {HTMLImageElement} image the marked image
 * @param {object} options { value: {x, y, zoom}, label(key, values), onCommit({x, y, zoom}) }
 */
export function attachCrop(doc, image, options) {
    const { label, onCommit } = options;
    const holder = image.closest('[data-cayu-entry]') ?? image.closest('[data-cayu-block]');
    let value = { ...options.value };
    let saved = { ...value };
    let whole = null;

    // the whole image, from the same server as the preview (the canvas may read it)
    const source = new doc.defaultView.Image();
    source.addEventListener('load', () => { whole = source; });
    source.src = image.dataset.cayuCropSrc;

    const canvas = doc.createElement('canvas');
    const draw = () => {
        if (!whole) {
            return;
        }
        const { left, top, side } = sectionOf(whole.naturalWidth, whole.naturalHeight, value);
        const drawn = Math.min(DRAWN_SIDE, side);
        canvas.width = drawn;
        canvas.height = drawn;
        canvas.getContext('2d').drawImage(whole, left, top, side, side, 0, 0, drawn, drawn);
        image.closest('picture')?.querySelectorAll('source').forEach(other => other.remove());
        image.removeAttribute('srcset');
        image.src = canvas.toDataURL('image/jpeg', 0.9);
    };
    const show = (next) => {
        value = { x: clamp(next.x, 0, 100), y: clamp(next.y, 0, 100), zoom: clamp(next.zoom, MIN_ZOOM, MAX_ZOOM) };
        slider.value = String(value.zoom);
        slider.setAttribute('aria-valuetext', label('editor.crop.zoomValue', { value: value.zoom }));
        draw();
    };
    const commit = () => {
        if (value.x !== saved.x || value.y !== saved.y || value.zoom !== saved.zoom) {
            saved = { ...value };
            onCommit(value);
        }
    };

    image.classList.add('cayu-edit-crop-image');
    image.title = label('editor.crop.hint');
    image.setAttribute('aria-description', label('editor.crop.keys'));

    // the zoom at the lower edge inside the image, shown while the pointer is on the image or the slider has the focus
    const bar = doc.createElement('span');
    bar.className = 'cayu-edit-crop';
    const slider = doc.createElement('input');
    slider.type = 'range';
    slider.min = String(MIN_ZOOM);
    slider.max = String(MAX_ZOOM);
    slider.step = String(ZOOM_STEP);
    slider.className = 'cayu-edit-crop__zoom';
    slider.setAttribute('aria-label', label('editor.crop.zoom'));
    const reset = doc.createElement('button');
    reset.type = 'button';
    reset.className = 'cayu-edit-crop__reset';
    reset.textContent = label('editor.crop.reset');
    bar.append(slider, reset);
    holder.appendChild(bar);
    show(value);

    const place = () => {
        const box = image.getBoundingClientRect();
        const area = holder.getBoundingClientRect();
        bar.style.setProperty('--cayu-crop-x', `${box.left - area.left + box.width / 2}px`);
        bar.style.setProperty('--cayu-crop-y', `${box.bottom - area.top}px`);
    };
    place();
    const observer = new doc.defaultView.ResizeObserver(place);
    observer.observe(image);

    slider.addEventListener('input', () => show({ ...value, zoom: Number(slider.value) }));
    slider.addEventListener('change', commit);
    // the bar belongs to the image, not to the entry around it
    bar.addEventListener('click', (event) => event.stopPropagation());
    reset.addEventListener('click', () => {
        show({ x: CENTER, y: CENTER, zoom: MIN_ZOOM });
        commit();
    });

    // dragging moves the section; a click without moving goes on to the image chooser
    let dragging = false;
    image.addEventListener('pointerdown', (press) => {
        if (press.button !== 0 || !whole) {
            return;
        }
        press.preventDefault();
        const start = { ...value };
        const shown = contentSide(doc, image);
        const move = (event) => {
            const dx = event.clientX - press.clientX;
            const dy = event.clientY - press.clientY;
            if (!dragging && Math.hypot(dx, dy) < DRAG_START) {
                return;
            }
            if (!dragging) {
                dragging = true;
                image.setPointerCapture(press.pointerId);
                image.classList.add('cayu-edit-crop-image--dragging');
            }
            show(dragged(whole.naturalWidth, whole.naturalHeight, start, dx, dy, shown));
        };
        const end = () => {
            image.removeEventListener('pointermove', move);
            image.classList.remove('cayu-edit-crop-image--dragging');
            if (dragging) {
                commit();
            }
        };
        image.addEventListener('pointermove', move);
        image.addEventListener('pointerup', end, { once: true });
        image.addEventListener('pointercancel', end, { once: true });
    });
    // before the image chooser (registered later on the same image): after a drag the click is not one
    image.addEventListener('click', (event) => {
        if (dragging) {
            dragging = false;
            event.preventDefault();
            event.stopImmediatePropagation();
        }
    }, { capture: true });

    let timer = null;
    image.addEventListener('keydown', (event) => {
        const next = {
            ArrowLeft: { ...value, x: value.x - KEY_STEP }, ArrowRight: { ...value, x: value.x + KEY_STEP },
            ArrowUp: { ...value, y: value.y - KEY_STEP }, ArrowDown: { ...value, y: value.y + KEY_STEP },
            '+': { ...value, zoom: value.zoom + ZOOM_STEP }, '-': { ...value, zoom: value.zoom - ZOOM_STEP },
        }[event.key];
        if (!next || !whole) {
            return;
        }
        event.preventDefault();
        event.stopPropagation();
        show(next);
        // several key presses in a row are saved once
        clearTimeout(timer);
        timer = setTimeout(commit, KEYS_SAVE_DELAY);
    });
    image.addEventListener('blur', () => {
        clearTimeout(timer);
        commit();
    });
    return bar;
}

/** Side of the shown square without the frame some themes draw around photos (padding, border). */
function contentSide(doc, image) {
    const style = doc.defaultView.getComputedStyle(image);
    const inner = image.clientWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight);
    return Math.max(1, inner);
}
