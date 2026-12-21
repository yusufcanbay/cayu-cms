/** Pure helpers of cayu-code-input: line numbers, the start of a line, indenting with Tab. */

/** One step of indentation: four spaces, as in the themes' CSS. */
export const INDENT = '    ';

/** "1\n2\n3" for a text of three lines — at least one line, also when empty. */
export function lineNumbers(text) {
    const count = text.split('\n').length;
    return Array.from({ length: count }, (_, index) => index + 1).join('\n');
}

/** Where line n (from 1) starts; beyond the last line its start, before the first 0. */
export function lineStart(text, line) {
    const lines = text.split('\n');
    const wanted = Math.min(Math.max(line, 1), lines.length);
    let at = 0;
    for (let index = 1; index < wanted; index++) {
        at += lines[index - 1].length + 1;
    }
    return at;
}

/**
 * Tab in the text: without a selection over lines four spaces at the cursor; with one, every line it touches indented. Shift+Tab takes up to four
 * spaces from the start of each line touched. Gives the new text and the new selection.
 */
export function indented(text, start, end, back) {
    const multiLine = text.slice(start, end).includes('\n');
    if (!back && !multiLine) {
        return { text: text.slice(0, start) + INDENT + text.slice(end), start: start + INDENT.length, end: start + INDENT.length };
    }
    const from = text.lastIndexOf('\n', start - 1) + 1;
    // the whole last line touched, not only up to the cursor
    const lineEnd = text.indexOf('\n', end) < 0 ? text.length : text.indexOf('\n', end);
    const lines = text.slice(from, lineEnd).split('\n');
    const shifts = [];
    const changed = lines.map((line) => {
        if (!back) {
            shifts.push(INDENT.length);
            return INDENT + line;
        }
        let spaces = 0;
        while (spaces < INDENT.length && line[spaces] === ' ') {
            spaces++;
        }
        shifts.push(-spaces);
        return line.slice(spaces);
    });
    const total = shifts.reduce((sum, shift) => sum + shift, 0);
    // the cursor never goes before the start of its line (Shift+Tab in the spaces taken away)
    const lastFrom = text.lastIndexOf('\n', end - 1) + 1;
    const newLastFrom = Math.max(from, lastFrom + total - shifts[shifts.length - 1]);
    const newStart = Math.max(from, start + shifts[0]);
    const newEnd = Math.max(newLastFrom, end + total);
    return { text: text.slice(0, from) + changed.join('\n') + text.slice(lineEnd), start: newStart, end: newEnd };
}
