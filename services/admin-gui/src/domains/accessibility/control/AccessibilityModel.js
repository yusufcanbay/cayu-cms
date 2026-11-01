/* Accessibility without the browser: where a hint leads, when the statement is due — tested on their own. */

/** Where the editor opens a hint: the page, in its view, with the block selected. */
export const hintHref = (pageId, view, blockId) =>
    `/admin/pages/${pageId}?view=${encodeURIComponent(view)}&block=${encodeURIComponent(blockId)}`;

/** The yearly check is due: the last one is more than eleven months ago. */
export function statementDue(reviewed, today = new Date()) {
    if (!reviewed) {
        return false;
    }
    const due = new Date(reviewed);
    due.setMonth(due.getMonth() + 11);
    return today >= due;
}

