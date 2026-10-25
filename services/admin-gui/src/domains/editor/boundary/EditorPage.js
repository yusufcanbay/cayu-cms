import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorCode } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { promptDialog } from '../../../shared/components/PromptDialog.js';
import { baseLanguage, isEasy, pageTitle } from '../../../shared/utils/views.js';
import { loadComponents, loadForms, loadPage, loadPreview, loadSite, publishPage, savePage, savePageTemplate } from '../../pages/control/PageControl.js';
import { FrameEditor } from '../control/FrameEditor.js';
import { fieldSchema, moveBlock, moveBlockTo, newBlock, writeValue } from '../control/EditorModel.js';
import { addBlockDialog } from './AddBlockDialog.js';
import { blockPanel } from './BlockPanel.js';
import { pagePanel } from './PagePanel.js';
import { pickMedia } from '../../media/boundary/MediaPicker.js';
import { createMap, loadMedia } from '../../media/control/MediaControl.js';

const AUTOSAVE_DELAY = 800;

/**
 * Editor of one page: the page as it looks on the website (iframe with the real theme), texts edited directly in
 * it, a view switcher (DE | DE Leicht | EN), a side panel for the selected component or the page settings.
 * Drafts are saved automatically; publishing is a separate step.
 */
class EditorPage extends BaseElement {
    constructor() {
        super();
        this.state = {
            loading: true, page: null, site: null, schemas: {}, view: null, panel: null, selectedId: null,
            status: 'saved', message: null, error: null,
        };
        this._saveTimer = null;
        this._saving = Promise.resolve();
        this._dirty = false;
    }

    /** Vaadin Router lifecycle: the page id from /admin/pages/:id */
    onBeforeEnter(location) {
        this.pageId = location.params.id;
    }

    connectedCallback() {
        super.connectedCallback();
        this._onBeforeUnload = (e) => {
            if (this._dirty) {
                e.preventDefault();
            }
        };
        window.addEventListener('beforeunload', this._onBeforeUnload);
        this._load();
    }

    disconnectedCallback() {
        window.removeEventListener('beforeunload', this._onBeforeUnload);
        if (this._dirty) {
            this._saveNow();
        }
        super.disconnectedCallback();
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _load() {
        try {
            const [page, site, components, forms, media] = await Promise.all([loadPage(this.pageId), loadSite(),
                loadComponents(), loadForms(), loadMedia()]);
            const schemas = Object.fromEntries(components.map(schema => [schema.type, schema]));
            const view = page.translations[site.defaultLanguage] ? site.defaultLanguage : Object.keys(page.translations)[0];
            this._set({ loading: false, page, site, schemas, view, forms, media });
            await this._refreshPreview();
        } catch {
            this._set({ loading: false, error: get('errors.load') });
        }
    }

    // ── Saving ────────────────────────────────────────────────────────────────

    _changed() {
        this._dirty = true;
        this._set({ status: 'unsaved' });
        clearTimeout(this._saveTimer);
        this._saveTimer = setTimeout(() => this._saveNow(), AUTOSAVE_DELAY);
    }

    /** Saves the draft (serialised: one request at a time). Keeps the local content so typing is never disturbed. */
    _saveNow() {
        clearTimeout(this._saveTimer);
        if (!this._dirty) {
            return this._saving;
        }
        this._saving = this._saving.then(async () => {
            if (!this._dirty) {
                return;
            }
            this._dirty = false;
            const { page } = this.state;
            this._set({ status: 'saving' });
            try {
                const saved = await savePage(page.id, {
                    translations: page.translations,
                    content: page.content,
                    postDate: page.postDate ?? null,
                    version: page.version,
                });
                page.version = saved.version;
                page.postDate = saved.postDate;
                page.views = saved.views;
                page.status = saved.status;
                page.unpublishedChanges = saved.unpublishedChanges;
                this._set({ status: 'saved', error: null });
                this.frameEditor?.markMissing(page.views[this.state.view]?.missing);
            } catch (err) {
                this._dirty = true;
                this._set({ status: 'error', error: this._errorText(err) });
            }
        });
        return this._saving;
    }

    async _saveAndRefresh() {
        this._dirty = true;
        await this._saveNow();
        if (this.state.status !== 'error') {
            await this._refreshPreview();
        }
    }

    _errorText(err) {
        const code = errorCode(err);
        if (!code) {
            return get('errors.generic');
        }
        const text = get(`errors.${code}`);
        return text.startsWith('[') ? get('errors.generic') : text;
    }

    // ── Preview ───────────────────────────────────────────────────────────────

    async _refreshPreview() {
        const frame = this.querySelector('.cayu-editor__frame');
        if (!frame) {
            return;
        }
        const scrollY = frame.contentWindow?.scrollY ?? 0;
        const htmlText = await loadPreview(this.state.page.id, this.state.view);
        await new Promise((resolve) => {
            frame.onload = resolve;
            frame.srcdoc = htmlText;
        });
        const { page, view, schemas } = this.state;
        this.frameEditor = new FrameEditor(frame, {
            schemas,
            blocks: page.content.blocks,
            view,
            missing: page.views[view]?.missing,
            label: (key, values) => get(key, values),
            onChange: (blockId, path, value) => this._onText(blockId, path, value),
            onAction: (action, blockId, path) => this._onAction(action, blockId, path),
            onMove: (blockId, insertAt) => this._onMove(blockId, insertAt),
            onLink: () => promptDialog({
                title: get('editor.link'), label: get('fields.link'), hint: get('fieldHints.url'),
                confirmLabel: get('editor.linkInsert'),
            }),
        });
        this.frameEditor.attach();
        frame.contentWindow.scrollTo(0, scrollY);
    }

    _onText(blockId, path, value) {
        const block = this.state.page.content.blocks.find(b => b.id === blockId);
        writeValue(block, this.state.schemas[block.type], path, this.state.view, value);
        this._changed();
    }

    // ── Component actions ─────────────────────────────────────────────────────

    async _onAction(action, blockId, path) {
        const blocks = this.state.page.content.blocks;
        const index = blocks.findIndex(b => b.id === blockId);
        const block = blocks[index];
        if (action === 'media') {
            await this._chooseImage(block, path);
        } else if (action === 'up' || action === 'down') {
            if (moveBlock(blocks, index, action === 'up' ? -1 : 1)) {
                await this._saveAndRefresh();
                this.frameEditor?.scrollTo(blockId);
            }
        } else if (action === 'delete') {
            const name = this.state.schemas[block.type] ? get(`components.${block.type}`) : get('editor.unknownComponent');
            if (await confirmDialog({ title: get('editor.deleteTitle'), text: get('editor.deleteText', { name }),
                confirmLabel: get('pages.delete.confirm'), danger: true })) {
                blocks.splice(index, 1);
                if (this.state.selectedId === blockId) {
                    this._set({ panel: null, selectedId: null });
                }
                await this._saveAndRefresh();
            }
        } else if (action === 'settings') {
            this._set({ panel: 'block', selectedId: blockId });
            this.querySelector('.cayu-editor__panel h2')?.focus();
        } else if (action === 'insert') {
            await this._insert(index + 1);
        }
    }

    /** A component dragged to another place in the page. */
    async _onMove(blockId, insertAt) {
        const blocks = this.state.page.content.blocks;
        if (moveBlockTo(blocks, blocks.findIndex(b => b.id === blockId), insertAt)) {
            await this._saveAndRefresh();
            this.frameEditor?.scrollTo(blockId);
        }
    }

    /** Opens the chooser for the field's kind of media (image, video, subtitles); a map is made from the address. */
    async _chooseImage(block, path) {
        const schema = this.state.schemas[block.type];
        const kind = fieldSchema(schema, path)?.accept ?? 'image';
        if (kind === 'map') {
            await this._createMap(block, path);
            return;
        }
        const mediaId = await pickMedia({ language: this.state.site.defaultLanguage, kind });
        if (mediaId) {
            writeValue(block, schema, path, this.state.view, mediaId);
            // names of newly uploaded media for the side panel
            this.state.media = await loadMedia();
            await this._saveAndRefresh();
            this.triggerViewUpdate();
        }
    }

    /** "Save as template": the current draft (saved first) becomes an own template for new pages. */
    async _saveAsTemplate() {
        const { page, site } = this.state;
        const name = await promptDialog({
            title: get('editor.saveAsTemplate'), label: get('editor.templateName'),
            value: pageTitle(page, site.defaultLanguage), confirmLabel: get('common.save'),
        });
        if (!name?.trim()) {
            return;
        }
        try {
            await this._saveNow();
            await savePageTemplate(name.trim(), page.id);
            this._set({ error: null, message: get('editor.templateSaved', { name: name.trim() }) });
        } catch (err) {
            this._set({ error: this._errorText(err), message: null });
        }
    }

    /** Asks the server for a map picture of the block's address — the only moment anything is loaded from OpenStreetMap. */
    async _createMap(block, path) {
        const address = block.data?.address?.trim();
        if (!address) {
            this._set({ error: get('errors.map.addressMissing'), message: null });
            return;
        }
        this._set({ error: null, message: get('editor.mapCreating') });
        try {
            const map = await createMap(address, this.state.view);
            const schema = this.state.schemas[block.type];
            writeValue(block, schema, path, this.state.view, map.mediaId);
            block.data.lat = map.lat;
            block.data.lon = map.lon;
            this.state.media = await loadMedia();
            this._set({ message: get('editor.mapCreated') });
            await this._saveAndRefresh();
            this.triggerViewUpdate();
        } catch (err) {
            this._set({ error: this._errorText(err), message: null });
        }
    }

    async _insert(position) {
        const type = await addBlockDialog(Object.values(this.state.schemas));
        if (!type) {
            return;
        }
        const blocks = this.state.page.content.blocks;
        const block = newBlock(this.state.schemas[type], blocks);
        blocks.splice(position, 0, block);
        await this._saveAndRefresh();
        this.frameEditor?.scrollTo(block.id);
        this.frameEditor?.doc.querySelector(`[data-cayu-block="${block.id}"] .cayu-editable`)?.focus();
    }

    // ── Views and page settings ───────────────────────────────────────────────

    _viewLabel(view) {
        const language = baseLanguage(view).toUpperCase();
        return isEasy(view) ? `${language} ${get('views.easy')}` : language;
    }

    async _switchView(view) {
        await this._saveNow();
        this._set({ view });
        await this._refreshPreview();
    }

    _addView(view) {
        const { page, site } = this.state;
        const source = page.translations[site.defaultLanguage] ?? Object.values(page.translations)[0];
        page.translations[view] = isEasy(view)
            ? { slug: null, title: source.title, description: null }
            : { slug: page.translations[baseLanguage(view)]?.slug ?? source.slug, title: source.title, description: null };
        this._saveAndRefresh().then(() => this._switchView(view));
    }

    async _removeView(view) {
        if (!await confirmDialog({ title: get('editor.removeViewTitle', { view: this._viewLabel(view) }),
            text: get('editor.removeViewText'), confirmLabel: get('editor.removeView'), danger: true })) {
            return;
        }
        const { page } = this.state;
        delete page.translations[view];
        if (this.state.view === view) {
            this.state.view = Object.keys(page.translations)[0];
        }
        await this._saveAndRefresh();
    }

    async _publish() {
        await this._saveNow();
        if (this.state.status === 'error') {
            return;
        }
        try {
            const published = await publishPage(this.state.page.id);
            Object.assign(this.state.page, { status: published.status, views: published.views, unpublishedChanges: published.unpublishedChanges });
            const online = Object.keys(published.views).filter(v => published.views[v].published).map(v => this._viewLabel(v));
            const offline = Object.keys(published.views).filter(v => !published.views[v].published)
                .map(v => `${this._viewLabel(v)} (${get('views.missing', { count: published.views[v].missing.length })})`);
            this._set({
                message: offline.length
                    ? get('editor.publishedPartly', { online: online.join(', '), offline: offline.join(', ') })
                    : get('editor.published', { online: online.join(', ') }),
                error: null,
            });
        } catch (err) {
            this._set({ error: this._errorText(err), message: null });
        }
    }

    // ── View ──────────────────────────────────────────────────────────────────

    _statusText() {
        return get(`editor.status.${this.state.status}`);
    }

    _panel() {
        const { panel, page, site, view, schemas, selectedId } = this.state;
        if (panel === 'page') {
            return html`
                <h2 class="cayu-panel__title" tabindex="-1">${get('editor.pageSettings')}</h2>
                ${pagePanel({
                    page, site, view, viewLabel: (v) => this._viewLabel(v),
                    onChange: () => this._saveAndRefresh(),
                    onAddView: (v) => this._addView(v),
                    onRemoveView: (v) => this._removeView(v),
                    onSaveTemplate: () => this._saveAsTemplate(),
                })}`;
        }
        const block = page.content.blocks.find(b => b.id === selectedId);
        if (panel === 'block' && block && schemas[block.type]) {
            const doc = this.frameEditor?.doc;
            const inlinePaths = new Set([...(doc?.querySelectorAll(`[data-cayu-block="${block.id}"] [data-cayu-field]`) ?? [])]
                .map(element => element.dataset.cayuField));
            return html`
                <h2 class="cayu-panel__title" tabindex="-1">${get(`components.${block.type}`)}</h2>
                ${blockPanel({
                    block, schema: schemas[block.type], view, inlinePaths, forms: this.state.forms, media: this.state.media,
                    onChooseImage: (path) => this._chooseImage(block, path),
                    easyEnabled: (site.easyLanguages ?? []).length > 0,
                    onChange: () => this._saveAndRefresh().then(() => this.triggerViewUpdate()),
                })}`;
        }
        return '';
    }

    view() {
        const { loading, page, site, view, panel, message, error, status } = this.state;
        if (loading) {
            return html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>`;
        }
        if (!page) {
            return html`<div class="pf-page"><div class="pf-banner pf-banner--error" role="alert">${error}</div></div>`;
        }
        const title = pageTitle(page, site.defaultLanguage);
        const views = Object.keys(page.translations).sort((a, b) => a.localeCompare(b));
        return html`
            <div class="cayu-editor">
                <header class="cayu-editor__bar">
                    <a class="pf-icon-btn" href="/admin/pages" aria-label="${get('editor.back')}" title="${get('editor.back')}">
                        ${icon('arrow-left')}
                    </a>
                    <h1 class="cayu-editor__title">${title}</h1>
                    <div class="cayu-editor__views" role="group" aria-label="${get('editor.viewSwitch')}">
                        ${views.map(v => html`
                            <button type="button" class="pf-chip ${v === view ? 'pf-chip--selected' : ''}" aria-pressed="${v === view}"
                                @click="${() => v !== view && this._switchView(v)}">
                                ${this._viewLabel(v)}
                                ${page.views[v]?.missing.length ? html`<span class="cayu-editor__missing">${page.views[v].missing.length}<span class="pf-visually-hidden"> ${get('editor.missingTexts')}</span></span>` : ''}
                            </button>`)}
                    </div>
                    <span class="cayu-editor__status cayu-editor__status--${status}" role="status">${this._statusText()}</span>
                    <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._insert(page.content.blocks.length)}">
                        ${icon('plus')} ${get('editor.addComponent')}
                    </button>
                    <button type="button" class="pf-btn pf-btn--text" aria-pressed="${panel === 'page'}"
                        @click="${() => this._set({ panel: panel === 'page' ? null : 'page' })}">
                        ${icon('settings')} ${get('editor.pageSettings')}
                    </button>
                    <button type="button" class="pf-btn pf-btn--filled" @click="${() => this._publish()}">${get('pages.actions.publishShort')}</button>
                </header>
                <div aria-live="polite">${message ? html`<div class="pf-banner pf-banner--success">${message}</div>` : ''}</div>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                <div class="cayu-editor__body">
                    <iframe class="cayu-editor__frame" title="${get('editor.previewTitle', { title, view: this._viewLabel(view) })}"></iframe>
                    ${panel ? html`
                        <aside class="cayu-editor__panel" aria-label="${get('editor.panel')}">
                            <button type="button" class="pf-icon-btn cayu-editor__panel-close" aria-label="${get('editor.closePanel')}"
                                @click="${() => this._set({ panel: null, selectedId: null })}">${icon('x')}</button>
                            ${this._panel()}
                        </aside>` : ''}
                </div>
            </div>
        `;
    }
}

customElements.define('cayu-editor-page', EditorPage);
