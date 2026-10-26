/*
 * The small text editor of CaYu: one toolbar for formatted text — in the page editor (inside the preview frame) and in
 * the admin (e.g. the note of a form). Only what the server keeps (paragraphs, bold, italic, lists, links); no
 * headings (own component), no underline (looks like a link), no colours or sizes (design and theme decide).
 * Works on any document, so the same code serves the frame and the admin page.
 */
import { icon } from '../icons.js';

/** id = document.execCommand name (except link/unlink); key = shortcut with Ctrl/⌘; state = shown as pressed. */
export const RICH_COMMANDS = [
    { id: 'bold', icon: 'format-bold', label: 'richText.bold', key: 'b', state: true },
    { id: 'italic', icon: 'format-italic', label: 'richText.italic', key: 'i', state: true },
    { id: 'insertUnorderedList', icon: 'list', label: 'richText.bulletList', state: true },
    { id: 'insertOrderedList', icon: 'list-numbers', label: 'richText.numberedList', state: true },
    { id: 'link', icon: 'link', label: 'richText.link', key: 'k', state: true },
    { id: 'unlink', icon: 'unlink', label: 'richText.unlink' },
    { id: 'removeFormat', icon: 'clear-formatting', label: 'richText.clear' },
];

const MAC = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);

/** The link around the cursor or selection, if any. */
export function linkAt(doc) {
    const node = doc.getSelection()?.anchorNode;
    const element = node?.nodeType === 1 ? node : node?.parentElement;
    return element?.closest('a') ?? null;
}

/**
 * Toolbar with a button per command. Arrow keys move between the buttons (one tab stop, as a toolbar should);
 * mousedown keeps the selection in the text. label(key) gives the texts.
 */
export function createRichToolbar(doc, label, onCommand) {
    const toolbar = doc.createElement('div');
    toolbar.className = 'cayu-rich-toolbar';
    toolbar.setAttribute('role', 'toolbar');
    toolbar.setAttribute('aria-label', label('richText.toolbar'));
    RICH_COMMANDS.forEach((command, index) => {
        const button = doc.createElement('button');
        button.type = 'button';
        button.className = `cayu-rich-toolbar__button cayu-rich-toolbar__button--${command.id}`;
        button.dataset.command = command.id;
        button.tabIndex = index === 0 ? 0 : -1;
        const text = label(command.label) + (command.key ? ` (${MAC ? '⌘' : 'Strg+'}${command.key.toUpperCase()})` : '');
        button.title = text;
        button.setAttribute('aria-label', text);
        if (command.state) {
            button.setAttribute('aria-pressed', 'false');
        }
        button.appendChild(doc.importNode(icon(command.icon, 18), true));
        button.addEventListener('mousedown', (e) => e.preventDefault());
        button.addEventListener('click', () => onCommand(command.id));
        toolbar.appendChild(button);
    });
    toolbar.addEventListener('keydown', (e) => {
        const buttons = [...toolbar.querySelectorAll('button')];
        const current = buttons.indexOf(doc.activeElement);
        const next = { ArrowRight: current + 1, ArrowLeft: current - 1, Home: 0, End: buttons.length - 1 }[e.key];
        if (next === undefined || current < 0) {
            return;
        }
        e.preventDefault();
        const target = buttons[(next + buttons.length) % buttons.length];
        buttons.forEach(button => { button.tabIndex = button === target ? 0 : -1; });
        target.focus();
    });
    return toolbar;
}

/** Pressed/disabled state of the buttons for where the cursor is. */
export function updateToolbar(doc, toolbar) {
    const link = linkAt(doc);
    for (const button of toolbar.querySelectorAll('button')) {
        const id = button.dataset.command;
        if (id === 'link') {
            button.setAttribute('aria-pressed', String(Boolean(link)));
        } else if (id === 'unlink') {
            button.disabled = !link;
        } else if (button.hasAttribute('aria-pressed')) {
            let active = false;
            try {
                active = doc.queryCommandState(id);
            } catch {
                active = false;
            }
            button.setAttribute('aria-pressed', String(active));
        }
    }
}

/** The command for a Ctrl/⌘ shortcut, or null. */
export function shortcut(e) {
    if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey) {
        return null;
    }
    return RICH_COMMANDS.find(command => command.key === e.key.toLowerCase())?.id ?? null;
}

/**
 * Runs a command on the editable element. A link asks for its address (promptLink(current) → url|null): with the
 * cursor in a link it changes that link, without a selection the address itself becomes the text.
 */
export async function runCommand(doc, target, id, promptLink) {
    const selection = doc.getSelection();
    if (id === 'link' || id === 'unlink') {
        const link = linkAt(doc);
        if (link) {
            // the whole link, not just the part under the cursor
            const range = doc.createRange();
            range.selectNodeContents(link);
            selection.removeAllRanges();
            selection.addRange(range);
        }
        if (id === 'unlink') {
            doc.execCommand('unlink');
        } else {
            const saved = selection.rangeCount ? selection.getRangeAt(0).cloneRange() : null;
            const url = await promptLink(link?.getAttribute('href') ?? '');
            target.focus();
            if (saved) {
                selection.removeAllRanges();
                selection.addRange(saved);
            }
            if (url) {
                if (saved && saved.collapsed && !link) {
                    doc.execCommand('insertText', false, url);
                    const range = selection.getRangeAt(0);
                    range.setStart(range.endContainer, range.endOffset - url.length);
                    selection.removeAllRanges();
                    selection.addRange(range);
                }
                doc.execCommand('createLink', false, url);
            }
        }
    } else {
        doc.execCommand(id);
    }
    target.dispatchEvent(new Event('input', { bubbles: true }));
}

/** Pasting keeps only plain text — no Word formatting, no foreign markup. */
export function pastePlain(doc, e, singleLine = false) {
    e.preventDefault();
    const text = e.clipboardData.getData('text/plain');
    doc.execCommand('insertText', false, singleLine ? text.replace(/\s*\n\s*/g, ' ') : text);
}
