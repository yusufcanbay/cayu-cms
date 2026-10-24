import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { slugify, SLUG_PATTERN } from '../../../shared/utils/slug.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { addToMainMenu, createPage, deletePageTemplate, loadPageTemplates, templateName } from '../control/PageControl.js';

/**
 * "Neue Seite": title, address (suggested from the title until edited), type, template (empty page, built-in or own),
 * "show in main menu". Fires 'page-created' (detail = page) or 'cancel'.
 */
class NewPageDialog extends BaseElement {
    constructor() {
        super();
        this.language = 'de';
        this.state = { type: 'PAGE', title: '', slug: '', slugEdited: false, inMenu: true, saving: false, error: null, slugError: null,
            templates: [], template: '' };
    }

    connectedCallback() {
        this._opener = document.activeElement;
        this._onKey = (e) => {
            if (e.key === 'Escape' && !this.state.saving) {
                this._cancel();
            }
        };
        document.addEventListener('keydown', this._onKey);
        super.connectedCallback();
        this.querySelector('#cayu-new-title')?.focus();
        this._loadTemplates();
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

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    _onTitle(value) {
        this._set({ title: value, slug: this.state.slugEdited ? this.state.slug : slugify(value) });
    }

    _cancel() {
        this.dispatchEvent(new CustomEvent('cancel', { bubbles: true }));
    }

    async _submit(e) {
        e.preventDefault();
        const { type, title, slug, inMenu, template } = this.state;
        if (!SLUG_PATTERN.test(slug)) {
            this._set({ slugError: get('pages.new.slugInvalid') });
            return;
        }
        this._set({ saving: true, error: null, slugError: null });
        try {
            const page = await createPage({ type, translations: { [this.language]: { slug, title: title.trim() } },
                template: template || null });
            if (inMenu && type === 'PAGE') {
                await addToMainMenu(page.id, this.language, title.trim());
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
        const { type, title, slug, inMenu, saving, error, slugError, templates, template } = this.state;
        const prefix = type === 'POST' ? '/blog/' : '/';
        const chosen = templates.find(t => t.id === template);
        const own = templates.filter(t => !t.builtIn);
        const description = !chosen ? get('pages.templates.emptyHint')
            : chosen.builtIn ? get(`pages.templates.${chosen.id}.description`)
            : chosen.blockTypes.map(blockType => get(`components.${blockType}`)).join(', ');
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-new-heading"
                    @submit="${(e) => this._submit(e)}">
                    <h2 class="pf-dialog__title" id="cayu-new-heading">${get('pages.new.title')}</h2>
                    ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                    <div class="pf-dialog__body">
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-new-type">${get('pages.new.type')}</label>
                            <select class="pf-input pf-input--select" id="cayu-new-type"
                                @change="${(e) => this._set({ type: e.target.value })}">
                                <option value="PAGE" ?selected="${type === 'PAGE'}">${get('pages.type.PAGE')}</option>
                                <option value="POST" ?selected="${type === 'POST'}">${get('pages.type.POST')}</option>
                            </select>
                        </div>
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-new-title">${get('pages.new.pageTitle')}</label>
                            <input class="pf-input" id="cayu-new-title" required maxlength="255" autocomplete="off"
                                .value="${title}" @input="${(e) => this._onTitle(e.target.value)}">
                        </div>
                        <div class="pf-field ${slugError ? 'pf-field--error' : ''}">
                            <label class="pf-field__label" for="cayu-new-slug">${get('pages.new.address')}</label>
                            <span class="pf-field__hint" id="cayu-new-slug-hint">${get('pages.new.addressHint', { prefix })}</span>
                            <input class="pf-input" id="cayu-new-slug" required maxlength="200" autocomplete="off"
                                aria-describedby="cayu-new-slug-hint ${slugError ? 'cayu-new-slug-error' : ''}"
                                aria-invalid="${slugError ? 'true' : 'false'}"
                                .value="${slug}" @input="${(e) => this._set({ slug: e.target.value, slugEdited: true, slugError: null })}">
                            ${slugError ? html`<span class="pf-field__error" id="cayu-new-slug-error">${slugError}</span>` : ''}
                        </div>
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-new-template">${get('pages.templates.label')}</label>
                            <select class="pf-input pf-input--select" id="cayu-new-template" aria-describedby="cayu-new-template-hint"
                                @change="${(e) => this._set({ template: e.target.value })}">
                                <option value="" ?selected="${!template}">${get('pages.templates.empty')}</option>
                                <optgroup label="${get('pages.templates.builtIn')}">
                                    ${templates.filter(t => t.builtIn).map(t => html`
                                        <option value="${t.id}" ?selected="${t.id === template}">${templateName(t, get)}</option>`)}
                                </optgroup>
                                ${own.length ? html`
                                    <optgroup label="${get('pages.templates.own')}">
                                        ${own.map(t => html`<option value="${t.id}" ?selected="${t.id === template}">${t.name}</option>`)}
                                    </optgroup>` : ''}
                            </select>
                            <span class="pf-field__hint" id="cayu-new-template-hint">${description}</span>
                            ${chosen && !chosen.builtIn ? html`
                                <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                    @click="${() => this._deleteTemplate(chosen)}">${get('pages.templates.delete')}</button>` : ''}
                        </div>
                        ${type === 'PAGE' ? html`
                            <label class="pf-checkbox">
                                <input class="pf-checkbox__input" type="checkbox" .checked="${inMenu}"
                                    @change="${(e) => this._set({ inMenu: e.target.checked })}">
                                <span class="pf-checkbox__box" aria-hidden="true"></span>
                                <span class="pf-checkbox__label">${get('pages.new.inMenu')}</span>
                            </label>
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
