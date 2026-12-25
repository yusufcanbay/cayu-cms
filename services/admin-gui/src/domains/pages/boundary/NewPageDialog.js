import { html, render } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { SLUG_PATTERN } from '../../../shared/utils/slug.js';
import { confirmDialog, messageDialog } from '../../../shared/components/ConfirmDialog.js';
import { isAdmin, isLimited } from '../../../shared/session.js';
import store from '../../../store/Store.js';
import { templateName } from '../control/PageControl.js';
import { createNewPage, loadNewPageMenu, loadNewPageParents, loadNewPageTemplates, removePageTemplate } from '../control/NewPageRequests.js';
import { newPageChosen, newPageOpened, newPageSlugRefused, newPageSlugTyped, newPageTitleTyped } from '../entity/NewPageSlice.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { canHaveSubEntries, levelOf } from '../../menu/entity/MenuModel.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { holdDialog } from '../../../shared/components/Dialog.js';
import { PAGE_TYPE } from '../../../shared/contracts.js';

/**
 * "Neue Seite": title, address (suggested from the title until edited), type, template (empty page, built-in or own),
 * place in the main menu (none, own entry, or below a main entry — preset with .menuParent = index of that entry).
 * Fires 'page-created' (detail = page) or 'cancel'. The draft is in the store (newPage).
 */
class NewPageDialog extends BaseElement {
    constructor() {
        super();
        this.language = 'de';
        this.menuParent = null;
        this.presetType = null;
    }

    extractState(state) {
        return { ...state.newPage, ...state.newPage.draft };
    }

    connectedCallback() {
        // a question on top of it (delete a template?) takes Escape itself; while saving it stays
        this._release = holdDialog(this, () => {
            if (!this.state.saving) {
                this._cancel();
            }
        });
        // with areas only pages (no posts)
        const type = isLimited() ? PAGE_TYPE.PAGE : this.presetType ?? PAGE_TYPE.PAGE;
        store.dispatch(newPageOpened({ type, menu: this._presetMenu() }));
        super.connectedCallback();
        this.querySelector('#cayu-new-title')?.focus();
        store.dispatch(loadNewPageTemplates());
        if (isAdmin()) {
            store.dispatch(loadNewPageMenu());
        }
        if (isLimited()) {
            store.dispatch(loadNewPageParents());
        }
    }

    /** Where in the main menu the page goes at first: below a main entry when opened from it; none for editors (the menus are the admins'). */
    _presetMenu() {
        if (!isAdmin()) {
            return 'none';
        }
        return this.menuParent != null ? String(this.menuParent) : 'main';
    }

    /** Label of a menu entry in the dialog's language (else any). */
    _entryLabel(entry) {
        return entry.labels[this.language] || Object.values(entry.labels)[0] || entry.url || '…';
    }

    async _deleteTemplate(template) {
        const name = templateName(template, get);
        if (await confirmDialog({ title: get('pages.templates.deleteTitle'), text: get('pages.templates.deleteText', { name }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            await store.dispatch(removePageTemplate(template.id));
            this.querySelector('#cayu-new-template')?.focus();
        }
    }

    disconnectedCallback() {
        this._release();
        super.disconnectedCallback();
    }

    _cancel() {
        this.dispatchEvent(new CustomEvent('cancel', { bubbles: true }));
    }

    async _submit(event) {
        event.preventDefault();
        if (!SLUG_PATTERN.test(this.state.slug)) {
            store.dispatch(newPageSlugRefused('pages.new.slugInvalid'));
            return;
        }
        const created = await store.dispatch(createNewPage(this.language));
        if (!created.error) {
            await this._sayNotInMenu(created.meta.menuError);
            this.dispatchEvent(new CustomEvent('page-created', { bubbles: true, detail: created.payload }));
        }
    }

    /** The page exists, only its entry of the menu does not: said before the dialog goes, so nobody creates the page twice. */
    async _sayNotInMenu(menuError) {
        if (!menuError) {
            return;
        }
        // no reason when the person cancelled the passkey confirmation
        const reason = infoText(menuError) ?? '';
        await messageDialog({ title: get('pages.new.notInMenuTitle'), text: `${reason} ${get('pages.new.notInMenuText')}`.trim() });
    }

    /** Empty page, the templates that come with CaYu, the own ones (a group only when there are some). */
    _templateOptions(templates) {
        const own = templates.filter(candidate => !candidate.builtIn);
        const builtIn = templates.filter(candidate => candidate.builtIn).map(choice => ({ value: choice.id, label: templateName(choice, get) }));
        const options = [{ value: '', label: get('pages.templates.empty') }, { group: get('pages.templates.builtIn'), options: builtIn }];
        if (own.length) {
            options.push({ group: get('pages.templates.own'), options: own.map(choice => ({ value: choice.id, label: choice.name })) });
        }
        return options;
    }

    /** Own entry of the main menu, below one of its entries (indented by level), or none. */
    _menuOptions(mainMenu) {
        const parents = mainMenu.map((entry, index) => ({ entry, index })).filter(({ index }) => canHaveSubEntries(mainMenu, index))
            .map(({ entry, index }) => ({ value: String(index), label: `${'\u00a0\u00a0\u00a0'.repeat(levelOf(entry))}${this._entryLabel(entry)}` }));
        const options = [{ value: 'main', label: get('pages.new.menuMain') }];
        if (parents.length) {
            options.push({ group: get('pages.new.menuSubOf'), options: parents });
        }
        options.push({ value: 'none', label: get('pages.new.menuNone') });
        return options;
    }

    /** With areas: the pages of the areas, by their title in the dialog's language (else any). */
    _parentOptions(parents) {
        return parents.map(page => {
            const titles = Object.values(page.translations).map(translation => translation.title);
            return { value: page.id, label: page.translations[this.language]?.title || titles[0] || page.id };
        });
    }

    _choose(key, value) {
        store.dispatch(newPageChosen({ key, value }));
    }

    view() {
        const { type, title, slug, menu, mainMenu, parents, areaPage, saving, error, slugError, templates, template } = this.state;
        const prefix = type === PAGE_TYPE.POST ? '/blog/' : '/';
        const chosen = templates.find(candidate => candidate.id === template);
        const description = !chosen ? get('pages.templates.emptyHint')
            : chosen.builtIn ? get(`pages.templates.${chosen.id}.description`)
            : chosen.blockTypes.map(blockType => get(`components.${blockType}`)).join(', ');
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-new-heading"
                    @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-new-heading">${get('pages.new.title')}</h2>
                    ${errorBanner(infoText(error))}
                    <div class="pf-dialog__body">
                        ${isLimited() ? html`
                            <cayu-select control-id="cayu-new-parent" .label="${get('pages.new.below')}" .hint="${get('pages.new.belowHint')}"
                                .value="${areaPage}" .options="${this._parentOptions(parents)}"
                                @field-change="${(event) => this._choose('areaPage', event.detail.value)}"></cayu-select>` : html`
                            <cayu-select control-id="cayu-new-type" .label="${get('pages.new.type')}" .value="${type}"
                                .options="${[PAGE_TYPE.PAGE, PAGE_TYPE.POST].map(value => ({ value, label: get(`pages.type.${value}`) }))}"
                                @field-change="${(event) => this._choose('type', event.detail.value)}"></cayu-select>`}
                        <cayu-input control-id="cayu-new-title" required maxlength="255" autocomplete="off" .label="${get('pages.new.pageTitle')}"
                            .value="${title}" @field-change="${(event) => store.dispatch(newPageTitleTyped(event.detail.value))}"></cayu-input>
                        <cayu-input control-id="cayu-new-slug" required maxlength="200" autocomplete="off" .label="${get('pages.new.address')}"
                            .hint="${get('pages.new.addressHint', { prefix })}" .error="${slugError ? get(slugError) : null}"
                            .value="${slug}" @field-change="${(event) => store.dispatch(newPageSlugTyped(event.detail.value))}"></cayu-input>
                        <cayu-select control-id="cayu-new-template" .label="${get('pages.templates.label')}" .hint="${description}" .value="${template}"
                            .options="${this._templateOptions(templates)}"
                            @field-change="${(event) => this._choose('template', event.detail.value)}"></cayu-select>
                        ${chosen && !chosen.builtIn ? html`
                            <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                @click="${() => this._deleteTemplate(chosen)}">${get('pages.templates.delete')}</button>` : ''}
                        ${type === PAGE_TYPE.PAGE && isAdmin() ? html`
                            <cayu-select control-id="cayu-new-menu" .label="${get('pages.new.inMenu')}" .value="${menu}"
                                .options="${this._menuOptions(mainMenu)}"
                                @field-change="${(event) => this._choose('menu', event.detail.value)}"></cayu-select>` : ''}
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
