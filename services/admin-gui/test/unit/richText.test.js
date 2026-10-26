// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { RICH_COMMANDS, createRichToolbar, shortcut } from '../../src/shared/utils/richText.js';

describe('richText', () => {
    it('offersOnlyWhatTheServerKeeps', () => {
        expect(RICH_COMMANDS.map(command => command.id))
            .toEqual(['bold', 'italic', 'insertUnorderedList', 'insertOrderedList', 'link', 'unlink', 'removeFormat']);
    });

    it('knowsTheShortcuts', () => {
        expect(shortcut({ ctrlKey: true, key: 'b' })).toBe('bold');
        expect(shortcut({ metaKey: true, key: 'I' })).toBe('italic');
        expect(shortcut({ ctrlKey: true, key: 'k' })).toBe('link');
        expect(shortcut({ ctrlKey: true, shiftKey: true, key: 'b' })).toBeNull();
        expect(shortcut({ key: 'b' })).toBeNull();
    });

    it('isAToolbarWithOneTabStopAndPressedStates', () => {
        const used = [];
        const toolbar = createRichToolbar(document, (key) => key, (id) => used.push(id));
        document.body.appendChild(toolbar);
        const buttons = [...toolbar.querySelectorAll('button')];

        expect(toolbar.getAttribute('role')).toBe('toolbar');
        expect(buttons.map(button => button.tabIndex)).toEqual([0, -1, -1, -1, -1, -1, -1]);
        expect(buttons[0].getAttribute('aria-pressed')).toBe('false');
        expect(buttons[5].hasAttribute('aria-pressed')).toBe(false);
        expect(buttons[0].getAttribute('aria-label')).toMatch(/^richText\.bold \((⌘|Strg\+)B\)$/);

        // arrow keys move the tab stop, End/Home jump, the ends wrap around
        buttons[0].focus();
        toolbar.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
        expect(document.activeElement).toBe(buttons[1]);
        expect(buttons[1].tabIndex).toBe(0);
        toolbar.dispatchEvent(new KeyboardEvent('keydown', { key: 'End', bubbles: true }));
        expect(document.activeElement).toBe(buttons[6]);
        toolbar.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
        expect(document.activeElement).toBe(buttons[0]);

        buttons[3].click();
        expect(used).toEqual(['insertOrderedList']);
    });
});
