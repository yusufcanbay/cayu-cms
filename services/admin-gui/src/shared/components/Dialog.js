import { nothing, render } from '../../libs/lit-html.js';
import { focusInAdmin } from '../utils/focus.js';

// dialogs open right now, the newest last — Escape only closes the one on top
const openDialogs = [];
// what the dialog on top put out of reach — not what was inert anyway (e.g. the body of a closed accordion)
let outOfReach = [];

/** Tab, a click or a screen reader reach only the dialog on top: everything beside it, up to <body>, is inert. */
function keepInTopDialog() {
    outOfReach.forEach(element => element.removeAttribute('inert'));
    outOfReach = [];
    for (let inside = openDialogs.at(-1); inside?.parentElement && inside !== document.body; inside = inside.parentElement) {
        const beside = [...inside.parentElement.children].filter(element => element !== inside && !element.hasAttribute('inert'));
        beside.forEach(element => element.setAttribute('inert', ''));
        outOfReach.push(...beside);
    }
}

function opened(dialog) {
    openDialogs.push(dialog);
    keepInTopDialog();
}

function closed(dialog) {
    openDialogs.splice(openDialogs.indexOf(dialog), 1);
    keepInTopDialog();
}

/**
 * A dialog that is an element of its own (not made by openDialog) takes part in the same order: it keeps the keyboard in itself, Escape only
 * reaches the one on top (a question opened above it takes Escape itself), and the focus goes back to where it was when it closes.
 * Call when it opens; the function returned when it closes.
 */
export function holdDialog(dialog, onEscape) {
    const opener = document.activeElement;
    const onKey = (event) => {
        if (event.key === 'Escape' && openDialogs.at(-1) === dialog) {
            onEscape();
        }
    };
    opened(dialog);
    document.addEventListener('keydown', onKey);
    return () => {
        document.removeEventListener('keydown', onKey);
        closed(dialog);
        opener?.focus?.();
    };
}

/**
 * Opens a modal dialog in its own place below <body>; resolves with what it was closed with.
 * build({ host, close, draw }) sets the dialog up and returns { view, focus, closed }: view() gives its content (drawn
 * again on draw()), focus is where the focus goes first — a selector or a function, closed() is called once it is closed
 * (e.g. to stop following the store). Escape closes with escapeResult, then the focus goes back to where it was before.
 */
export function openDialog(build, { escapeResult = null } = {}) {
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const host = document.createElement('div');
        document.body.appendChild(host);
        let view = () => nothing;
        let onClosed = () => {};
        const draw = () => render(view(), host);
        const onKey = (event) => {
            if (event.key === 'Escape' && openDialogs.at(-1) === host) {
                close(escapeResult);
            }
        };
        const close = (result) => {
            document.removeEventListener('keydown', onKey);
            render(nothing, host);
            host.remove();
            closed(host);
            onClosed();
            opener?.focus?.();
            resolve(result);
        };
        opened(host);
        document.addEventListener('keydown', onKey);
        const dialog = build({ host, close, draw });
        view = dialog.view;
        onClosed = dialog.closed ?? onClosed;
        draw();
        if (typeof dialog.focus === 'function') {
            dialog.focus();
        } else if (dialog.focus) {
            focusInAdmin(host.querySelector(dialog.focus));
        }
    });
}
