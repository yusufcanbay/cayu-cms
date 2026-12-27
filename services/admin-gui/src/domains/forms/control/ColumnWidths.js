/*
 * Widths of the form builder's side columns (field palette left, field editor right) — taken over from Praxisflow:
 * dragged with the mouse, kept in the browser (localStorage), per PC, not per user. null = default width from the CSS.
 */
const KEY = 'cayu.formBuilder.columns';

// The form preview in the middle keeps at least this much room
export const PREVIEW_MIN = 420;
export const LIMITS = { palette: { min: 160, max: 420 }, editor: { min: 320, max: 900 } };

export function loadWidths() {
    try {
        const stored = JSON.parse(localStorage.getItem(KEY) ?? 'null');
        return {
            palette: Number.isFinite(stored?.palette) ? stored.palette : null,
            editor:  Number.isFinite(stored?.editor)  ? stored.editor  : null,
        };
    } catch {
        // storage blocked or its content damaged: the widths of the start
        return { palette: null, editor: null };
    }
}

export function saveWidths(widths) {
    if (widths.palette === null && widths.editor === null) {
        localStorage.removeItem(KEY);
    } else {
        localStorage.setItem(KEY, JSON.stringify(widths));
    }
}

/** Width within the column's limits that leaves the preview its minimum room. */
export function clampWidth(column, width, available) {
    const { min, max } = LIMITS[column];
    const room = Number.isFinite(available) ? available - PREVIEW_MIN : max;
    return Math.round(Math.max(min, Math.min(width, max, room)));
}
