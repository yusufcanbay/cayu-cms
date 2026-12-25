import { createRichToolbar, runCommand, updateToolbar } from '../../../../shared/utils/richText.js';
import { TOOLBAR_HIDE_DELAY } from './frameTiming.js';

/**
 * The small toolbar for formatted text in the preview: shown at the text being typed, its buttons format it.
 * Methods of FrameEditor (FrameEditor.js puts them on its prototype): this is the FrameEditor.
 */
export const richToolbarParts = {
    /** The shared toolbar of formatted text (shared/utils/richText.js), shown where the text is being edited. */
    _createRichToolbar() {
        const toolbar = createRichToolbar(this.doc, this.options.label, (command) => this._format(command), { headings: true });
        toolbar.hidden = true;
        // leaving the toolbar (Tab) hides it like leaving the text
        toolbar.addEventListener('focusout', () => setTimeout(() => this._hideRichToolbarUnlessFocused(), TOOLBAR_HIDE_DELAY));
        this.doc.body.appendChild(toolbar);
        this.richToolbar = toolbar;
        this.doc.addEventListener('selectionchange', () => {
            if (!this.richToolbar.hidden) {
                updateToolbar(this.doc, this.richToolbar);
            }
        });
        // a long component scrolled: the toolbar stays at the top of the view
        const follow = () => {
            if (!this.richToolbar.hidden) {
                this._placeRichToolbar(false);
            }
        };
        this.doc.defaultView.addEventListener('scroll', follow, { passive: true });
        // the page moved under the toolbar (a font or an image loaded late, a text grew): it moves along
        const observer = new this.doc.defaultView.ResizeObserver(follow);
        observer.observe(this.doc.body);
        this.doc.fonts?.addEventListener('loadingdone', follow);
    },

    _showRichToolbar(element, field) {
        this.richTarget = element;
        this.richToolbar.hidden = false;
        // subheadings only in long texts (text, text and image)
        this.richToolbar.querySelector('[data-command="heading"]').hidden = !field.headings;
        // new lines become paragraphs (what the server keeps), not divs
        this.doc.execCommand('defaultParagraphSeparator', false, 'p');
        updateToolbar(this.doc, this.richToolbar);
        this._placeRichToolbar(true);
    },

    /**
     * Places the toolbar above the component being edited — never over its text — horizontally where was clicked.
     * When the top of a long component has scrolled away, it stays at the top of the view. The coordinates are
     * computed, so they are the one thing set as style (CSS variables).
     */
    _placeRichToolbar(again, clickX = null) {
        const target = this.richTarget;
        const win = this.doc.defaultView;
        const component = (target.closest('[data-cayu-block]') ?? target).getBoundingClientRect();
        const bar = this.richToolbar.getBoundingClientRect();
        const gap = 8;
        if (again || this._richLeft == null) {
            const selection = this.doc.getSelection();
            const caret = selection.rangeCount && target.contains(selection.anchorNode)
                ? [...selection.getRangeAt(0).getClientRects()].find(rect => rect.height > 0) : null;
            // where was clicked; with the keyboard where the cursor is
            const left = clickX ?? (caret ? caret.left : target.getBoundingClientRect().left + bar.width / 2);
            this._richLeft = Math.max(gap, Math.min(left - bar.width / 2, win.innerWidth - bar.width - gap));
        }
        const top = Math.max(component.top - bar.height - gap, gap);
        this.richToolbar.style.setProperty('--cayu-rich-left', `${this._richLeft + win.scrollX}px`);
        this.richToolbar.style.setProperty('--cayu-rich-top', `${top + win.scrollY}px`);
    },

    _hideRichToolbarUnlessFocused() {
        const active = this.doc.activeElement;
        if (!this.richToolbar.contains(active) && active !== this.richTarget) {
            this.richToolbar.hidden = true;
        }
    },

    /**
     * The level a subheading shows on the website (see SiteTemplateExtensions.subheadings): below the block's own
     * heading h3, otherwise h2 right below the page title.
     */
    _subheadingTag(element) {
        const block = element.closest('[data-cayu-block]') ?? element;
        const blockHeading = [...block.querySelectorAll('h2')].some(heading => !element.contains(heading) && heading.textContent.trim());
        return blockHeading ? 'h3' : 'h2';
    },

    async _format(command) {
        if (this.richTarget) {
            const headingTag = this._subheadingTag(this.richTarget);
            await runCommand(this.doc, this.richTarget, command, (current) => this.options.onLink(current), headingTag);
            updateToolbar(this.doc, this.richToolbar);
        }
    },
};
