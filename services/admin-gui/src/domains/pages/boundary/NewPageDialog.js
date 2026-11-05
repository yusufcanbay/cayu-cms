import { html, render } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { slugify, SLUG_PATTERN } from '../../../shared/utils/slug.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { isAdmin } from '../../../shared/session.js';
import { addToMainMenu, createPage, deletePageTemplate, loadMenu, loadPageTemplates, templateName } from '../control/PageControl.js';
import { canHaveSubEntries, levelOf } from '../../menu/control/MenuModel.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { isDialogOpen } from '../../../shared/components/Dialog.js';
import { MENU, PAGE_TYPE } from '../../../shared/contracts.js';

/**
 * "Neue Seite": title, address (suggested from the title until edited), type, template (empty page, built-in or own),
 * place in the main menu (none, own entry, or below a main entry — preset with .menuParent = index of that entry).
 * Fires 'page-created' (detail = page) or 'cancel'.
 */
class NewPageDialog extends BaseElement {
    constructor() {
        super();
        this.language = 'de';
        this.menuParent = null;
        this.presetType = null;
        this.state = { type: PAGE_TYPE.PAGE, title: '', slug: '', slugEdited: false, menu: 'main', mainMenu: [], saving: false, error: null,
            slugError: null, templates: [], template: '' };
    }

    connectedCallback() {
        this._opener = document.activeElement;
        this._onKey = (event) => {
            // a question on top of it (delete a template?) takes Escape itself
            if (event.key === 'Escape' && !this.state.saving && !isDialogOpen()) {
                this._cancel();
            }
        };
        document.addEventListener('keydown', this._onKey);
        if (this.menuParent != null) {
            this.state.menu = String(this.menuParent);
        }
        if (this.presetType) {
            this.state.type = this.presetType;
        }
        if (!isAdmin()) {
            // the menus are the admins' (the server refuses editors)
            this.state.menu = 'none';
        }
        super.connectedCallback();
        this.querySelector('#cayu-new-title')?.focus();
        this._loadTemplates();
        this._loadMenu();
    }

    async _loadMenu() {
        if (!isAdmin()) {
            return;
        }
        try {
            this._set({ mainMenu: await loadMenu(MENU.MAIN) });
        } catch {
            // without the menu the page can still be added as an own entry
        }
    }

    /** Label of a menu entry in the dialog's language (else any). */
    _entryLabel(entry) {
        return entry.labels[this.language] || Object.values(entry.labels)[0] || entry.url || '…';
    }

    async _loadTemplates() {
        try {
            this._set({ templates: await loadPageTemplates() });
        } catch {
            // without templates the dialog still makes empty pages
        }
    }

    async _deleteTemplate(template) {
        const name = templateName(template, get);
        if (await confirmDialog({ title: get('pages.templates.deleteTitle'), text: get('pages.templates.deleteText', { name }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            await deletePageTemplate(template.id);
            this._set({ template: '' });
            await this._loadTemplates();
            this.querySelector('#cayu-new-template')?.focus();
        }
    }

    disconnectedCallback() {
        document.removeEventListener('keydown', this._onKey);
        this._opener?.focus?.();
        super.disconnectedCallback();
    }

    _onTitle(value) {
        this._set({ title: value, slug: this.state.slugEdited ? this.state.slug : slugify(value) });
    }

    _cancel() {
        this.dispatchEvent(new CustomEvent('cancel', { bubbles: true }));
    }

    async _submit(event) {
        event.preventDefault();
        const { type, title, slug, menu, template } = this.state;
        if (!SLUG_PATTERN.test(slug)) {
            this._set({ slugError: get('pages.new.slugInvalid') });
            return;
        }
        this._set({ saving: true, error: null, slugError: null });
        try {
            const page = await createPage({ type, translations: { [this.language]: { slug, title: title.trim() } },
                template: template || null });
            if (menu !== 'none' && type === PAGE_TYPE.PAGE) {
                await addToMainMenu(page.id, this.language, title.trim(), menu === 'main' ? null : Number(menu));
            }
            this.dispatchEvent(new CustomEvent('page-created', { bubbles: true, detail: page }));
        } catch (err) {
            const code = errorCode(err);
            if (code === 'page.slugTaken' || code === 'page.slugReserved') {
                this._set({ saving: false, slugError: get(`errors.${code}`) });
            } else {
                this._set({ saving: false, error: get('errors.generic') });
            }
        }
    }

    view() {
        const { type, title, slug, menu, mainMenu, saving, error, slugError, templates, template } = this.state;
        const prefix = type === PAGE_TYPE.POST ? '/blog/' : '/';
        const chosen = templates.find(candidate => candidate.id === template);
        const own = templates.filter(candidate => !candidate.builtIn);
        const description = !chosen ? get('pages.templates.emptyHint')
            : chosen.builtIn ? get(`pages.templates.${chosen.id}.description`)
            : chosen.blockTypes.map(blockType => get(`components.${blockType}`)).join(', ');
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-new-heading"
                    @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-new-heading">${get('pages.new.title')}</h2>
                    ${errorBanner(error)}
                    <div class="pf-dialog__body">
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-new-type">${get('pages.new.type')}</label>
                            <select class="pf-input pf-input--select" id="cayu-new-type"
                                @change="${(event) => this._set({ type: event.target.value })}">
                                <option value="${PAGE_TYPE.PAGE}" ?selected="${type === PAGE_TYPE.PAGE}">${get(`pages.type.${PAGE_TYPE.PAGE}`)}</option>
                                <option value="${PAGE_TYPE.POST}" ?selected="${type === PAGE_TYPE.POST}">${get(`pages.type.${PAGE_TYPE.POST}`)}</option>
                            </select>
                        </div>
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-new-title">${get('pages.new.pageTitle')}</label>
                            <input class="pf-input" id="cayu-new-title" required maxlength="255" autocomplete="off"
                                .value="${title}" @input="${(event) => this._onTitle(event.target.value)}">
                        </div>
                        <div class="pf-field ${slugError ? 'pf-field--error' : ''}">
                            <label class="pf-field__label" for="cayu-new-slug">${get('pages.new.address')}</label>
                            <span class="pf-hint" id="cayu-new-slug-hint">${get('pages.new.addressHint', { prefix })}</span>
                            <input class="pf-input" id="cayu-new-slug" required maxlength="200" autocomplete="off"
                                aria-describedby="cayu-new-slug-hint ${slugError ? 'cayu-new-slug-error' : ''}"
                                aria-invalid="${slugError ? 'true' : 'false'}"
                                .value="${slug}" @input="${(event) => this._set({ slug: event.target.value, slugEdited: true, slugError: null })}">
                            ${slugError ? html`<span class="pf-field__error" id="cayu-new-slug-error">${slugError}</span>` : ''}
                        </div>
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-new-template">${get('pages.templates.label')}</label>
                            <select class="pf-input pf-input--select" id="cayu-new-template" aria-describedby="cayu-new-template-hint"
                                @change="${(event) => this._set({ template: event.target.value })}">
                                <option value="" ?selected="${!template}">${get('pages.templates.empty')}</option>
                                <optgroup label="${get('pages.templates.builtIn')}">
                                    ${templates.filter(candidate => candidate.builtIn).map(choice => html`
                                        <option value="${choice.id}" ?selected="${choice.id === template}">${templateName(choice, get)}</option>`)}
                                </optgroup>
                                ${own.length ? html`
                                    <optgroup label="${get('pages.templates.own')}">
                                        ${own.map(choice => html`<option value="${choice.id}" ?selected="${choice.id === template}">${choice.name}</option>`)}
                                    </optgroup>` : ''}
                            </select>
                            <span class="pf-hint" id="cayu-new-template-hint">${description}</span>
                            ${chosen && !chosen.builtIn ? html`
                                <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                    @click="${() => this._deleteTemplate(chosen)}">${get('pages.templates.delete')}</button>` : ''}
                        </div>
                        ${type === PAGE_TYPE.PAGE && isAdmin() ? html`
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-new-menu">${get('pages.new.inMenu')}</label>
                                <select class="pf-input pf-input--select" id="cayu-new-menu"
                                    @change="${(event) => this._set({ menu: event.target.value })}">
                                    <option value="main" ?selected="${menu === 'main'}">${get('pages.new.menuMain')}</option>
                                    ${mainMenu.some((entry, index) => canHaveSubEntries(mainMenu, index)) ? html`
                                        <optgroup label="${get('pages.new.menuSubOf')}">
                                            ${mainMenu.map((entry, index) => canHaveSubEntries(mainMenu, index) ? html`
                                                <option value="${index}" ?selected="${menu === String(index)}">${'\u00a0\u00a0\u00a0'.repeat(levelOf(entry))}${this._entryLabel(entry)}</option>` : '')}
                                        </optgroup>` : ''}
                                    <option value="none" ?selected="${menu === 'none'}">${get('pages.new.menuNone')}</option>
                                </select>
                            </div>
                        ` : ''}
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${saving}" @click="${() => this._cancel()}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('pages.new.create')}</button>
                    </div>
                </form>
            </div>
        `;
    }
}

customElements.define('cayu-new-page-dialog', NewPageDialog);

/** Opens the dialog on its own (e.g. from the editor), type preset (e.g. POST); resolves with the created page, or null. */
export function newPageDialog({ language, menuParent = null, type = null }) {
    return new Promise((resolve) => {
        const host = document.createElement('div');
        document.body.appendChild(host);
        const close = (page) => {
            render(html``, host);
            host.remove();
            resolve(page);
        };
        render(html`<cayu-new-page-dialog .language="${language}" .menuParent="${menuParent}" .presetType="${type}"
            @cancel="${() => close(null)}" @page-created="${(event) => close(event.detail)}"></cayu-new-page-dialog>`, host);
    });
}
