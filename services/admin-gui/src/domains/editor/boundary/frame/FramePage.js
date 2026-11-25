import { pastePlain } from '../../../../shared/utils/richText.js';
import { SITE_PART } from '../../../../shared/contracts.js';

/**
 * The texts of the page and of the website typed where they show: posts in a list, page fields, the date of a post, name, logo and footer of the website.
 * Methods of FrameEditor (FrameEditor.js puts them on its prototype): this is the FrameEditor.
 */
export const pageParts = {
    /** Posts in a list (latest posts) are not texts of this page — their link opens the post in the editor. */
    _preparePosts(doc) {
        doc.querySelectorAll('a[data-cayu-post]').forEach((link) => {
            const hint = this.options.label('editor.editPost', { title: link.textContent.trim() });
            link.title = hint;
            link.setAttribute('aria-label', hint);
            link.addEventListener('click', () => {
                this.options.onAction('post', link.closest('[data-cayu-block]')?.dataset.cayuBlock, link.dataset.cayuPost);
            });
        });
    },

    /**
     * Texts of the page itself, typed where they show — e.g. the short text below a post's title (it also appears in
     * the list of posts). One line of plain text.
     */
    _preparePageFields(doc) {
        const { label } = this.options;
        doc.querySelectorAll('[data-cayu-page-field]').forEach((element) => {
            const name = element.dataset.cayuPageField;
            const fieldLabel = label(`editor.pageField.${name}`);
            element.setAttribute('contenteditable', 'plaintext-only');
            element.setAttribute('role', 'textbox');
            element.setAttribute('aria-label', fieldLabel);
            element.setAttribute('spellcheck', 'true');
            element.dataset.placeholder = fieldLabel;
            element.classList.add('cayu-editable');
            this._singleLine(element);
            element.addEventListener('input', () => {
                const value = element.innerText.replace(/\s+/g, ' ').trim();
                this.options.onPageField(name, value);
            });
        });
    },

    /**
     * The date of a post below its title: a click (or Enter) opens the browser's calendar right there; the chosen date
     * is saved. A draft without a date says when it gets one.
     */
    _preparePageDate(doc) {
        const { label } = this.options;
        doc.querySelectorAll('[data-cayu-page-date]').forEach((element) => {
            const current = element.dataset.cayuPageDate;
            const text = element.textContent.trim();
            element.setAttribute('role', 'button');
            element.setAttribute('tabindex', '0');
            element.setAttribute('aria-label', current ? label('editor.changeDate', { date: text }) : label('editor.pageField.postDate'));
            element.dataset.placeholder = label('editor.pageField.postDate');
            element.classList.add('cayu-editable', 'cayu-edit-date');
            const picker = doc.createElement('input');
            picker.type = 'date';
            picker.className = 'cayu-edit-date__picker';
            picker.value = current;
            picker.tabIndex = -1;
            picker.setAttribute('aria-hidden', 'true');
            element.after(picker);
            picker.addEventListener('change', () => {
                if (picker.value) {
                    this.options.onPageDate(picker.value);
                }
            });
            const open = (event) => {
                event.preventDefault();
                try {
                    picker.showPicker();
                } catch {
                    picker.focus();
                }
            };
            element.addEventListener('click', open);
            element.addEventListener('keydown', (event) => {
                if (event.key === 'Enter' || event.key === ' ') {
                    open(event);
                }
            });
        });
    },

    /**
     * Name and logo of the website in the header, the short text of the footer with columns: typed right there, a
     * click on the logo (or "+ Logo") chooses another — for admins (the settings of the website are theirs); for others
     * header and footer stay as they are.
     */
    _prepareSite(doc) {
        const { label } = this.options;
        doc.querySelectorAll('[data-cayu-site]').forEach((element) => {
            const what = element.dataset.cayuSite;
            if (!this.options.menu) {
                if (!element.matches('img, .cayu-header__name') && !(element.matches('.cayu-footer__text') && element.textContent.trim())) {
                    element.remove();
                }
                return;
            }
            if (what === SITE_PART.FOOTER_TEXT) {
                this._prepareFooterText(element);
                return;
            }
            if (what === SITE_PART.NAME) {
                element.setAttribute('contenteditable', 'plaintext-only');
                element.setAttribute('role', 'textbox');
                element.setAttribute('aria-label', label('editor.site.name'));
                element.title = label('editor.site.name');
                element.dataset.placeholder = label('editor.site.name');
                element.classList.add('cayu-editable');
                element.addEventListener('click', (event) => event.preventDefault());
                this._singleLine(element);
                element.addEventListener('input', () => {
                    const value = element.innerText.replace(/\s+/g, ' ').trim();
                    if (value) {
                        this.options.onSiteName(value);
                    }
                });
                return;
            }
            // SITE_PART.LOGO: the image, or the place for one
            const text = label(element.matches('img') ? 'editor.site.changeLogo' : 'editor.site.addLogo');
            element.title = text;
            element.classList.add('cayu-edit-logo');
            if (!element.matches('img')) {
                element.textContent = `+ ${label('editor.site.logo')}`;
            }
            this._actAsButton(element, text, () => this.options.onAction('logo'));
        });
    },

    /** The short text of the footer: a few lines of plain text, saved for this language view. */
    _prepareFooterText(element) {
        const { label } = this.options;
        element.setAttribute('contenteditable', 'plaintext-only');
        element.setAttribute('role', 'textbox');
        element.setAttribute('aria-multiline', 'true');
        element.setAttribute('aria-label', label('editor.site.footerText'));
        element.title = label('editor.site.footerText');
        element.dataset.placeholder = label('editor.site.footerTextPlaceholder');
        element.classList.add('cayu-editable');
        element.addEventListener('paste', (event) => pastePlain(this.doc, event, false));
        element.addEventListener('input', () => {
            const value = element.innerText.replace(/\n{3,}/g, '\n\n').trim();
            this.options.onSiteFooterText(value);
        });
    },
};
