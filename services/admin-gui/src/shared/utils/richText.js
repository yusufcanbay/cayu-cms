/*
 * The small text editor of CaYu: one toolbar for formatted text — in the page editor (inside the preview frame) and in
 * the admin (e.g. the note of a form). Only what the server keeps (paragraphs, bold, italic, lists, links, and in long
 * texts subheadings); no underline (looks like a link), no colours or sizes (design and theme decide).
 * Pasting keeps that structure and drops everything else. Works on any document, so the same code serves the frame
 * and the admin page.
 */
import { icon } from '../icons.js';

/**
 * id = document.execCommand name (except heading/link/unlink); key = shortcut with Ctrl/⌘; state = shown as pressed;
 * headings = only in texts that may have subheadings.
 */
export const RICH_COMMANDS = [
    { id: 'heading', icon: 'heading', label: 'richText.heading', state: true, headings: true },
    { id: 'bold', icon: 'format-bold', label: 'richText.bold', key: 'b', state: true },
    { id: 'italic', icon: 'format-italic', label: 'richText.italic', key: 'i', state: true },
    { id: 'insertUnorderedList', icon: 'list', label: 'richText.bulletList', state: true },
    { id: 'insertOrderedList', icon: 'list-numbers', label: 'richText.numberedList', state: true },
    { id: 'link', icon: 'link', label: 'richText.link', key: 'k', state: true },
    { id: 'unlink', icon: 'unlink', label: 'richText.unlink' },
    { id: 'removeFormat', icon: 'clear-formatting', label: 'richText.clear' },
];

const MAC = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);

/** The subheading around the cursor, if any. */
export function headingAt(doc) {
    const node = doc.getSelection()?.anchorNode;
    const element = node?.nodeType === 1 ? node : node?.parentElement;
    return element?.closest('h2, h3') ?? null;
}

/** The link around the cursor or selection, if any. */
export function linkAt(doc) {
    const node = doc.getSelection()?.anchorNode;
    const element = node?.nodeType === 1 ? node : node?.parentElement;
    return element?.closest('a') ?? null;
}

/**
 * Toolbar with a button per command. Arrow keys move between the buttons (one tab stop, as a toolbar should);
 * mousedown keeps the selection in the text. label(key) gives the texts; headings adds the subheading button.
 */
export function createRichToolbar(doc, label, onCommand, { headings = false } = {}) {
    const toolbar = doc.createElement('div');
    toolbar.className = 'cayu-rich-toolbar';
    toolbar.setAttribute('role', 'toolbar');
    toolbar.setAttribute('aria-label', label('richText.toolbar'));
    const commands = RICH_COMMANDS.filter(command => headings || !command.headings);
    commands.forEach((command, index) => {
        const button = doc.createElement('button');
        button.type = 'button';
        button.className = `cayu-rich-toolbar__button cayu-rich-toolbar__button--${command.id}`;
        button.dataset.command = command.id;
        button.tabIndex = index === 0 ? 0 : -1;
        const text = label(command.label) + (command.key ? ` (${MAC ? '⌘' : `${label('richText.ctrl')}+`}${command.key.toUpperCase()})` : '');
        button.title = text;
        button.setAttribute('aria-label', text);
        if (command.state) {
            button.setAttribute('aria-pressed', 'false');
        }
        button.appendChild(doc.importNode(icon(command.icon, 18), true));
        button.addEventListener('mousedown', (event) => event.preventDefault());
        button.addEventListener('click', () => onCommand(command.id));
        toolbar.appendChild(button);
    });
    toolbar.addEventListener('keydown', (event) => {
        const buttons = [...toolbar.querySelectorAll('button:not([hidden])')];
        const current = buttons.indexOf(doc.activeElement);
        const next = { ArrowRight: current + 1, ArrowLeft: current - 1, Home: 0, End: buttons.length - 1 }[event.key];
        if (next === undefined || current < 0) {
            return;
        }
        event.preventDefault();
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
        if (id === 'heading') {
            button.setAttribute('aria-pressed', String(Boolean(headingAt(doc))));
        } else if (id === 'link') {
            button.setAttribute('aria-pressed', String(Boolean(link)));
        } else if (id === 'unlink') {
            button.disabled = !link;
        } else if (button.hasAttribute('aria-pressed')) {
            let active = false;
            try {
                active = doc.queryCommandState(id);
            } catch {
                // the browser does not know the state of this command: shown as off
                active = false;
            }
            button.setAttribute('aria-pressed', String(active));
        }
    }
}

/** The command for a Ctrl/⌘ shortcut, or null. */
export function shortcut(event) {
    if (!(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) {
        return null;
    }
    return RICH_COMMANDS.find(command => command.key === event.key.toLowerCase())?.id ?? null;
}

/**
 * Runs a command on the editable element. A link asks where it leads (promptLink(current) → url, { href, text },
 * '' to remove the link, or null when cancelled): with the cursor in a link it changes that link, without a selection
 * the text becomes the link's text (the address itself when there is none, e.g. a typed web address). The subheading
 * button turns the paragraph into a heading (headingTag, the level the website shows) and back.
 */
export async function runCommand(doc, target, id, promptLink, headingTag = 'h3') {
    const selection = doc.getSelection();
    if (id === 'heading') {
        const heading = headingAt(doc);
        doc.execCommand('formatBlock', false, heading ? 'p' : headingTag);
    } else if (id === 'link' || id === 'unlink') {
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
            const chosen = await promptLink(link?.getAttribute('href') ?? '');
            const url = typeof chosen === 'object' && chosen !== null ? chosen.href : chosen;
            target.focus();
            if (saved) {
                selection.removeAllRanges();
                selection.addRange(saved);
            }
            if (url === '' && link) {
                doc.execCommand('unlink');
            } else if (url) {
                if (saved && saved.collapsed && !link) {
                    const text = chosen?.text || url;
                    doc.execCommand('insertText', false, text);
                    const range = selection.getRangeAt(0);
                    range.setStart(range.endContainer, range.endOffset - text.length);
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
export function pastePlain(doc, event, singleLine = false) {
    event.preventDefault();
    const text = event.clipboardData.getData('text/plain');
    doc.execCommand('insertText', false, singleLine ? text.replace(/\s*\n\s*/g, ' ') : text);
}

/**
 * Pasting formatted text (from Word, a website, an e-mail): paragraphs, lists, bold, italic, links and — with
 * headingTag — subheadings stay, everything else goes (fonts, colours, classes, images, scripts). Without HTML on the
 * clipboard it pastes plain text. The server sanitizes again.
 */
export function pasteRich(doc, event, { headingTag = null } = {}) {
    const html = event.clipboardData.getData('text/html');
    if (!html) {
        pastePlain(doc, event);
        return;
    }
    event.preventDefault();
    const parsed = new DOMParser().parseFromString(html, 'text/html');
    const clean = cleanPastedHtml(parsed.body, headingTag);
    if (clean) {
        doc.execCommand('insertHTML', false, clean);
    } else {
        doc.execCommand('insertText', false, event.clipboardData.getData('text/plain'));
    }
}

const BLOCKS = new Set(['P', 'DIV', 'SECTION', 'ARTICLE', 'HEADER', 'FOOTER', 'MAIN', 'ASIDE', 'NAV', 'BLOCKQUOTE', 'PRE',
    'ADDRESS', 'FIGURE', 'FIGCAPTION', 'TABLE', 'THEAD', 'TBODY', 'TFOOT', 'TR', 'TD', 'TH', 'CAPTION', 'DL', 'DT', 'DD',
    'UL', 'OL', 'LI', 'H1', 'H2', 'H3', 'H4', 'H5', 'H6', 'HR', 'FORM', 'FIELDSET']);
const DROPPED = new Set(['SCRIPT', 'STYLE', 'TEMPLATE', 'NOSCRIPT', 'IFRAME', 'OBJECT', 'EMBED', 'SVG', 'IMG', 'PICTURE',
    'VIDEO', 'AUDIO', 'CANVAS', 'HEAD', 'TITLE', 'META', 'LINK', 'BUTTON', 'INPUT', 'SELECT', 'TEXTAREA']);
const HEADING = /^H[1-6]$/;
const SAFE_LINK = /^(https?:|mailto:|tel:)/i;

/** The allowed structure of pasted HTML (a parsed body) as HTML; empty when nothing readable is left. */
export function cleanPastedHtml(root, headingTag = null) {
    const blocks = [];
    let line = '';
    const flush = () => {
        const text = tidy(line);
        if (text) {
            blocks.push(`<p>${text}</p>`);
        }
        line = '';
    };
    const collect = (node) => {
        for (const child of node.childNodes) {
            const tag = child.nodeType === 1 ? child.tagName : '';
            if (DROPPED.has(tag)) {
                continue;
            }
            if (HEADING.test(tag)) {
                flush();
                const text = tidy(inline(child));
                const wrap = headingTag ?? 'p';
                if (text) {
                    blocks.push(`<${wrap}>${text}</${wrap}>`);
                }
            } else if (tag === 'UL' || tag === 'OL') {
                flush();
                const items = [...child.children].filter(item => item.tagName === 'LI')
                    .map(item => tidy(inline(item))).filter(Boolean);
                if (items.length) {
                    const list = tag.toLowerCase();
                    blocks.push(`<${list}>${items.map(item => `<li>${item}</li>`).join('')}</${list}>`);
                }
            } else if (BLOCKS.has(tag) || (tag && containsBlock(child))) {
                // also inline wrappers around whole paragraphs (Google Docs wraps everything in a <b>)
                flush();
                collect(child);
                flush();
            } else {
                line += inline(child);
            }
        }
    };
    collect(root);
    flush();
    return blocks.join('');
}

function containsBlock(element) {
    return [...element.querySelectorAll('*')].some(inner => BLOCKS.has(inner.tagName));
}

/** Text with bold, italic, links and line breaks; any other element only gives its text. */
function inline(node) {
    if (node.nodeType === 3) {
        return escapeHtml(node.nodeValue.replace(/[\s\u00a0]+/g, ' '));
    }
    if (node.nodeType !== 1 || DROPPED.has(node.tagName)) {
        return '';
    }
    const tag = node.tagName;
    if (tag === 'BR') {
        return '<br>';
    }
    const inner = [...node.childNodes].map(inline).join('');
    if (BLOCKS.has(tag)) {
        return `${inner} `;
    }
    if (!inner.trim()) {
        return inner;
    }
    const style = node.getAttribute('style') ?? '';
    const notBold = /font-weight:\s*(normal|[1-5]00)/i.test(style);
    const bold = ((tag === 'STRONG' || tag === 'B') && !notBold) || /font-weight:\s*(bold|[6-9]00)/i.test(style);
    const italic = tag === 'EM' || tag === 'I' || /font-style:\s*italic/i.test(style);
    let html = inner;
    if (italic) {
        html = `<em>${html}</em>`;
    }
    if (bold) {
        html = `<strong>${html}</strong>`;
    }
    const href = tag === 'A' ? (node.getAttribute('href') ?? '').trim() : '';
    if (SAFE_LINK.test(href)) {
        html = `<a href="${escapeHtml(href)}">${html}</a>`;
    }
    return html;
}

/** Without spaces used for indenting and without line breaks at the start or end. */
function tidy(html) {
    return html.replace(/ {2,}/g, ' ').replace(/^(\s|<br>)+|(\s|<br>)+$/g, '').replace(/\s*<br>\s*/g, '<br>');
}

function escapeHtml(text) {
    return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}
