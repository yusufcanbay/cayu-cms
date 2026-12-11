/*
 * Where the keyboard was in the preview, found again after the preview is drawn anew: the preview is replaced as a whole after every save, so
 * a control focused while the next one was loading (arrow keys right after dragging) would lose the focus. The place is the way from the body
 * down — the position among its siblings on each level —, which leads to the same control in the new preview, whose structure is the same.
 */

/** The way from the body to the focused element of the document, or null when nothing in it has the focus. */
export function focusPath(doc) {
    const path = [];
    let element = doc?.activeElement;
    if (!element || element === doc.body) {
        return null;
    }
    while (element && element !== doc.body) {
        const parent = element.parentElement;
        if (!parent) {
            // not inside the body (the focus left the document meanwhile)
            return null;
        }
        path.unshift([...parent.children].indexOf(element));
        element = parent;
    }
    return path;
}

/** The element at the end of the way in the document; null when the way leads nowhere there. */
export function elementAt(doc, path) {
    let element = doc?.body;
    for (const index of path ?? []) {
        element = element?.children[index];
    }
    return element ?? null;
}
