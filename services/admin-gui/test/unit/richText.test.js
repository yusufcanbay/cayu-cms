// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { RICH_COMMANDS, cleanPastedHtml, createRichToolbar, shortcut } from '../../src/shared/utils/richText.js';

describe('richText', () => {
    it('offersOnlyWhatTheServerKeeps', () => {
        expect(RICH_COMMANDS.map(command => command.id))
            .toEqual(['heading', 'bold', 'italic', 'insertUnorderedList', 'insertOrderedList', 'link', 'unlink', 'removeFormat']);
    });

    it('offersTheSubheadingOnlyInLongTexts', () => {
        const ids = (toolbar) => [...toolbar.querySelectorAll('button')].map(button => button.dataset.command);
        expect(ids(createRichToolbar(document, (key) => key, () => {}))).not.toContain('heading');
        expect(ids(createRichToolbar(document, (key) => key, () => {}, { headings: true }))[0]).toBe('heading');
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
        expect(buttons[0].getAttribute('aria-label')).toMatch(/^richText\.bold \((⌘|richText\.ctrl\+)B\)$/);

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

    describe('pasting', () => {
        const clean = (html, headingTag = null) => {
            const body = new DOMParser().parseFromString(html, 'text/html').body;
            return cleanPastedHtml(body, headingTag);
        };

        it('keepsParagraphsListsHeadingsBoldAndLinks', () => {
            const html = '<h2 style="color:red">Lebenslauf</h2><ul><li>2014: <b>Approbation</b></li><li>2015: Promotion</li></ul>'
                + '<p class="x">Mehr auf <a href="https://example.org" target="_blank">example.org</a></p>';
            expect(clean(html, 'h3')).toBe('<h3>Lebenslauf</h3><ul><li>2014: <strong>Approbation</strong></li><li>2015: Promotion</li></ul>'
                + '<p>Mehr auf <a href="https://example.org">example.org</a></p>');
        });

        it('makesHeadingsParagraphsWhereNoneAreAllowed', () => {
            expect(clean('<h1>Fachgebiet</h1><p>Innere Medizin</p>')).toBe('<p>Fachgebiet</p><p>Innere Medizin</p>');
        });

        it('dropsIndentingFontsImagesScriptsAndUnsafeLinks', () => {
            const html = '<div>&nbsp; &nbsp; <span style="font-family:Arial;color:#333">Innere Medizin</span><img src="x.png"></div>'
                + '<script>alert(1)</script><p><a href="javascript:alert(1)">Klick</a></p><p>&nbsp;</p>';
            expect(clean(html)).toBe('<p>Innere Medizin</p><p>Klick</p>');
        });

        it('readsGoogleDocsAndWord', () => {
            // Google Docs wraps everything in a <b> that is not bold and marks bold with a style
            const docs = '<meta charset="utf-8"><b style="font-weight:normal;" id="docs-internal-guid-1"><p><span style="font-weight:700">Kardiologie</span></p>'
                + '<p><span style="font-style:italic">seit 2019</span></p></b>';
            expect(clean(docs)).toBe('<p><strong>Kardiologie</strong></p><p><em>seit 2019</em></p>');
            const word = '<!--StartFragment--><p class="MsoNormal">Herz<o:p></o:p></p><p class="MsoNormal">und Kreislauf<o:p></o:p></p><!--EndFragment-->';
            expect(clean(word)).toBe('<p>Herz</p><p>und Kreislauf</p>');
        });

        it('escapesText', () => {
            expect(clean('<p>a &lt; b &amp; "c"</p>')).toBe('<p>a &lt; b &amp; &quot;c&quot;</p>');
        });
    });
});
