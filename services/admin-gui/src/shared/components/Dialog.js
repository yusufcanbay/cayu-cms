import { nothing, render } from '../../libs/lit-html.js';
import { focusInAdmin } from '../utils/focus.js';

// dialogs open right now, the newest last — Escape only closes the one on top
const openDialogs = [];

/** Whether a dialog of openDialog is open — a dialog of its own (an element) then leaves Escape to it. */
export const isDialogOpen = () => openDialogs.length > 0;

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
        let closed = () => {};
        const draw = () => render(view(), host);
        const onKey = (event) => {
            if (event.key === 'Escape' && openDialogs.at(-1) === host) {
                close(escapeResult);
            }
        };
        const close = (result) => {
            document.removeEventListener('keydown', onKey);
            openDialogs.splice(openDialogs.indexOf(host), 1);
            render(nothing, host);
            host.remove();
            closed();
            opener?.focus?.();
            resolve(result);
        };
        openDialogs.push(host);
        document.addEventListener('keydown', onKey);
        const dialog = build({ host, close, draw });
        view = dialog.view;
        closed = dialog.closed ?? closed;
        draw();
        if (typeof dialog.focus === 'function') {
            dialog.focus();
        } else if (dialog.focus) {
            focusInAdmin(host.querySelector(dialog.focus));
        }
    });
}
