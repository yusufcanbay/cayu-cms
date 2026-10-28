/**
 * Moves the focus to an element of the admin — also when the click came from the editor frame: Firefox keeps the
 * focus in the frame unless the window takes it back first, so the keyboard (Escape, Tab) would not reach a dialog.
 */
export function focusInAdmin(element) {
    if (!element) {
        return;
    }
    window.focus();
    element.focus();
}
