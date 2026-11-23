import { html, nothing } from '../../../libs/lit-html.js';
import { Router } from '../../../libs/vaadin-router.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { promptDialog } from '../../../shared/components/PromptDialog.js';
import { baseLanguage, isEasy, pageTitle, pageViews, publicPath } from '../../../shared/utils/views.js';
import { loadComponents, loadForms, loadPage, loadPreview, loadRevisionPreview, loadRevisions, loadSite, publishPage, restoreRevision,
    loadIcons, loadMenu, loadPages, saveMenu, savePage, savePageTemplate, unpublishPage } from '../../pages/control/PageControl.js';
import { newPageDialog } from '../../pages/boundary/NewPageDialog.js';
import { addEntry, forSaving, moveBranchBefore } from '../../menu/control/MenuModel.js';
import { menuEntryPanel } from './MenuEntryPanel.js';
import { isAdmin } from '../../../shared/session.js';
import { FrameEditor } from '../control/FrameEditor.js';
import { blockNotices, fieldSchema, moveBlock, moveBlockTo, newBlock, readValue, writeValue } from '../control/EditorModel.js';
import { addBlockDialog } from './AddBlockDialog.js';
import { iconDialog } from '../../../shared/components/IconDialog.js';
import { linkTargetDialog, richTextLinkDialog } from '../../../shared/components/LinkTargetDialog.js';
import { blockPanel, hasPanel, itemFields } from './BlockPanel.js';
import { createAddress, deleteAddress, loadAddresses, saveAddress } from '../control/AddressControl.js';
import { itemDialog } from './ItemDialog.js';
import { pagePanel } from './PagePanel.js';
import { versionsPanel } from './VersionsPanel.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { pickMedia } from '../../media/boundary/MediaPicker.js';
import { loadDesign, loadHomePage, saveDesign, saveSite } from '../../settings/control/SettingsControl.js';
import { createMap, loadMedia } from '../../media/control/MediaControl.js';
import { focusInAdmin } from '../../../shared/utils/focus.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { describeHint, loadPageHints } from '../../accessibility/control/AccessibilityControl.js';
import { publishCheckDialog } from '../../accessibility/boundary/PublishCheckDialog.js';
import { aiCheckDialog } from '../../accessibility/boundary/AiCheckDialog.js';
import { loadAiStatus } from '../../accessibility/control/AiControl.js';
import { ADDRESS_FIELDS, CROP_FIELD, FIELD_KIND, MEDIA_KIND, MENU, PAGE_STATUS, PAGE_TYPE } from '../../../shared/contracts.js';

const AUTOSAVE_DELAY = 800;

/**
 * Editor of one page: the page as it looks on the website (iframe with the real theme), texts edited directly in
 * it, a view switcher (DE | DE Leicht | EN), a side panel for the selected component or the page settings.
 * Drafts are saved automatically; publishing is a separate step. Earlier versions are shown read-only in the same
 * frame (state.viewing) and can be restored from there.
 */
class EditorPage extends BaseElement {
    constructor() {
        super();
        this.state = {
            loading: true, page: null, site: null, schemas: {}, view: null, panel: null, selectedId: null, hints: [], ai: { enabled: false },
            status: 'saved', message: null, error: null, revisions: null, viewing: null,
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
        this._onBeforeUnload = (event) => {
            if (this._dirty) {
                event.preventDefault();
            }
        };
        window.addEventListener('beforeunload', this._onBeforeUnload);
        // CaYu was updated: what is not saved yet is saved before the admin reloads
        this._onBeforeReload = (event) => {
            if (this._dirty) {
                event.detail.wait(this._saveNow());
            }
        };
        window.addEventListener('cayu-before-reload', this._onBeforeReload);
        this._load();
        // the AI check, if an admin switched it on — without it the editor is as before
        loadAiStatus().then(ai => this._set({ ai }));
    }

    disconnectedCallback() {
        window.removeEventListener('beforeunload', this._onBeforeUnload);
        window.removeEventListener('cayu-before-reload', this._onBeforeReload);
        if (this._dirty) {
            this._saveNow();
        }
        super.disconnectedCallback();
    }

    async _load() {
        try {
            const [page, site, components, forms, media, icons, pages, home, addresses] = await Promise.all([loadPage(this.pageId), loadSite(),
                loadComponents(), loadForms(), loadMedia(), loadIcons(), loadPages(), loadHomePage(), loadAddresses()]);
            const schemas = Object.fromEntries(components.map(schema => [schema.type, schema]));
            const shown = pageViews(page, site);
            // opened from a hint of the overview: its view and block (?view=de&block=b1)
            const params = new URLSearchParams(location.search);
            const asked = params.get('view');
            const view = shown.includes(asked) ? asked : shown.includes(site.defaultLanguage) ? site.defaultLanguage : shown[0];
            const posts = postsOf(pages);
            this._set({ loading: false, page, site, schemas, view, forms, media, icons, posts, pages, homePageId: home.pageId, addresses });
            await this._refreshPreview();
            if (params.get('block')) {
                await this._showBlock(view, params.get('block'));
            }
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
                this.frameEditor?.markNotices(this._notices());
                this._loadHints();
                if (this.state.panel === 'versions') {
                    this._loadRevisions();
                }
            } catch (err) {
                this._dirty = true;
                this._set({ status: 'error', error: errorText(err) });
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

    // ── Preview ───────────────────────────────────────────────────────────────

    async _refreshPreview() {
        const frame = this.querySelector('.cayu-editor__frame');
        if (!frame) {
            return;
        }
        const scrollY = frame.contentWindow?.scrollY ?? 0;
        const { viewing } = this.state;
        // the addresses too: which pages show them changes with every save
        const addresses = loadAddresses().catch(() => this.state.addresses);
        const htmlText = viewing
            ? await loadRevisionPreview(this.state.page.id, viewing.id, this._revisionView(viewing))
            : await loadPreview(this.state.page.id, this.state.view);
        await new Promise((resolve) => {
            frame.onload = resolve;
            frame.srcdoc = htmlText;
        });
        this.state.addresses = await addresses;
        if (viewing) {
            // an earlier version is only looked at
            this.frameEditor = null;
            FrameEditor.stayInPreview(frame.contentDocument);
            frame.contentWindow.scrollTo(0, scrollY);
            return;
        }
        const { page, view, schemas } = this.state;
        this.frameEditor = new FrameEditor(frame, {
            schemas,
            blocks: page.content.blocks,
            view,
            missing: page.views[view]?.missing,
            notices: this._notices(),
            drafts: this._draftPages(),
            label: (key, values) => get(key, values),
            onChange: (blockId, path, value) => this._onText(blockId, path, value),
            onAction: (action, blockId, path) => this._onAction(action, blockId, path),
            onMove: (blockId, insertAt) => this._onMove(blockId, insertAt),
            onOption: (blockId, name, value) => this._onOption(blockId, name, value),
            onPageField: (name, value) => this._onPageField(name, value),
            onPageDate: (iso) => this._onPageDate(iso),
            onSiteName: (name) => this._onSiteName(name),
            onSiteFooterText: (text) => this._onSiteFooterText(text),
            onMenuLabel: (menu, text) => this._onMenuLabel(menu, text),
            onLink: (current) => this._richTextLink(current),
            hasPanel: (blockId) => this._hasPanel(blockId),
            pageId: this.pageId,
            // forms with their targets: where the answers of a form block go
            forms: this.state.forms,
            // the entry of this page in a menu is edited beside it — the menus are the admins'
            menu: isAdmin(),
        });
        this.frameEditor.attach();
        frame.contentWindow.scrollTo(0, scrollY);
        this._loadHints();
        // the menu panel says left/right or up/down by how the preview shows the menu
        if (this.state.panel === 'menu') {
            this.triggerViewUpdate();
        }
    }

    /** Notes on the blocks in this view, with their texts: worked out here, and the accessibility hints of the server. */
    _notices() {
        const { page, schemas, view, hints } = this.state;
        const local = page.content.blocks.flatMap(block => blockNotices(block, schemas[block.type], view, this.state.media)
            .map(key => ({ blockId: block.id, text: get(`editor.notice.${key}`, { view: this._viewLabel(view) }) })));
        const checked = hints.map((hint) => {
            const text = describeHint(hint);
            return { blockId: hint.blockId, text: `${text.title} — ${text.why} ${text.better}` };
        });
        return [...local, ...checked];
    }

    /** The accessibility hints of this view (after each save): they mark their blocks. Never in the way of editing. */
    async _loadHints() {
        const { page, view } = this.state;
        try {
            const hints = await loadPageHints(page.id, view);
            if (view === this.state.view) {
                this._set({ hints });
                this.frameEditor?.markNotices(this._notices());
            }
        } catch {
            // without hints the editor works as before
        }
    }

    /**
     * A text of the page itself typed in the page (its title, the short text of a post): saved like any text. A page
     * keeps a title — an emptied one is not saved (the field shows it is missing).
     */
    _onPageField(name, value) {
        const translation = this.state.page.translations[this.state.view];
        if (!translation || (name === 'title' && !value)) {
            return;
        }
        translation[name] = value || null;
        this._changed();
        if (name === 'title') {
            // the title in the editor's bar too
            this.triggerViewUpdate();
        }
    }

    /** The name of the website typed in the header: saved a moment after typing stops (it applies to every page). */
    _onSiteName(name) {
        clearTimeout(this._siteTimer);
        this._siteTimer = setTimeout(async () => {
            try {
                const saved = await saveSite({ ...this.state.site, name });
                this._set({ site: saved, error: null });
            } catch (err) {
                this._set({ error: errorText(err) });
            }
        }, 600);
    }

    /** The short text of the footer typed in the footer: for this language view, saved a moment after typing stops. */
    _onSiteFooterText(text) {
        const view = this.state.view;
        clearTimeout(this._footerTimer);
        this._footerTimer = setTimeout(async () => {
            try {
                const footerText = { ...this.state.site.footerText, [view]: text.slice(0, 500) };
                const saved = await saveSite({ ...this.state.site, footerText });
                this._set({ site: saved, error: null });
            } catch (err) {
                this._set({ error: errorText(err) });
            }
        }, 600);
    }

    /** The logo clicked in the header (or "+ Logo"): another image from the media, for the whole website. */
    async _chooseLogo() {
        const mediaId = await pickMedia({ language: this.state.site.defaultLanguage, kind: 'image' });
        if (!mediaId) {
            return;
        }
        try {
            const design = await loadDesign();
            await saveDesign({ ...design, logoId: mediaId });
            await this._refreshPreview();
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    /** The date of a post chosen below its title: saved, and shown written out. */
    async _onPageDate(iso) {
        this.state.page.postDate = iso;
        await this._saveAndRefresh();
    }

    _onText(blockId, path, value) {
        const block = this.state.page.content.blocks.find(candidate => candidate.id === blockId);
        writeValue(block, this.state.schemas[block.type], path, this.state.view, value);
        this._changed();
    }

    // ── Component actions ─────────────────────────────────────────────────────

    async _onAction(action, blockId, path) {
        const blocks = this.state.page.content.blocks;
        const index = blocks.findIndex(candidate => candidate.id === blockId);
        const block = blocks[index];
        if (action === 'logo') {
            await this._chooseLogo();
        } else if (action === 'media') {
            await this._chooseImage(block, path);
        } else if (action === 'icon') {
            await this._chooseIcon(block, path);
        } else if (action === 'link') {
            await this._chooseLink(block, path);
        } else if (action.startsWith('entry-')) {
            await this._changeEntry(block, action, path);
        } else if (action === 'item') {
            const [, list, position] = path.match(/^(\w+)\[(\d+)\]$/);
            await this._editItem(block, list, Number(position), false);
        } else if (action === 'item-add') {
            block.data = block.data ?? {};
            block.data[path] = [...(block.data[path] ?? []), {}];
            await this._editItem(block, path, block.data[path].length - 1, true);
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
            focusInAdmin(this.querySelector('.cayu-editor__panel h2'));
        } else if (action === 'insert') {
            await this._insert(index + 1);
        } else if (action === 'open-page') {
            await this._openPage(path);
        } else if (action === 'menu-add') {
            await this._newMenuPage();
        } else if (action === 'menu-move') {
            await this._moveMenuEntry(path);
        } else if (action === 'menu-entry') {
            await this._openMenuEntry(blockId);
        } else if (action === 'edit-form') {
            // this page saved first; the form builder leads back here
            await this._saveNow();
            Router.go(`/admin/forms/${path}?page=${this.pageId}`);
        } else if (action === 'menu-entry-quiet') {
            await this._openMenuEntry(blockId, false);
        } else if (action === 'post') {
            // a post in "latest posts": its texts belong to the post, so it is opened (this page saved first)
            await this._saveNow();
            Router.go(`/admin/pages/${path}`);
        }
    }

    /** Opens the page of a menu entry clicked in the preview (this page saved first). */
    async _openPage(pageId) {
        await this._saveNow();
        Router.go(`/admin/pages/${pageId}`);
    }

    /** The entry of this page in a menu, edited beside the page. */
    async _openMenuEntry(menu, focus = true) {
        if (!focus && this.state.panel === 'menu' && this.state.menuEdit?.menu === menu) {
            return;
        }
        const [items, pages] = await Promise.all([loadMenu(menu), loadPages()]);
        // new sub pages since the editor opened: their state counts for the marks in the preview too
        this.state.pages = pages;
        const entry = items.find(item => item.pageId === this.pageId);
        if (entry) {
            this._backToCurrentWith({ panel: 'menu', selectedId: null, menuEdit: { menu, items, entry, pages } });
            if (focus) {
                focusInAdmin(this.querySelector('.cayu-editor__panel h2'));
            }
        }
    }

    /** The label of this page's menu entry typed in the menu: saved a moment after typing stops, for the view shown. */
    _onMenuLabel(menu, text) {
        clearTimeout(this._menuTimer);
        this._menuTimer = setTimeout(async () => {
            if (this.state.menuEdit?.menu !== menu) {
                await this._openMenuEntry(menu, false);
            }
            const edit = this.state.menuEdit;
            if (!edit) {
                return;
            }
            edit.entry.labels[this.state.view] = text;
            try {
                await saveMenu(menu, forSaving(menu, edit.items));
                this._set({ error: null });
            } catch (err) {
                this._set({ error: errorText(err) });
            }
        }, 600);
    }

    /** Applies a change to the menu and saves it at once; the preview shows the result. */
    async _changeMenu(mutate, removed = false) {
        const { menu, items } = this.state.menuEdit;
        mutate(items);
        try {
            await saveMenu(menu, forSaving(menu, items));
            this._set(removed ? { panel: null, menuEdit: null, error: null } : { error: null });
            await this._refreshPreview();
        } catch (err) {
            this._set({ error: errorText(err) });
            await this._openMenuEntry(menu);
        }
    }

    /** An existing page as the last sub entry of this page's entry; its labels are the page's titles. */
    _addSubEntry(pageId) {
        const { items, entry, pages } = this.state.menuEdit;
        const page = pages.find(candidate => candidate.id === pageId);
        const labels = Object.fromEntries(Object.entries(page.translations)
            .filter(([view]) => !isEasy(view)).map(([view, translation]) => [view, translation.title]));
        return this._changeMenu(list => addEntry(list, { labels, pageId, url: null }, items.indexOf(entry)));
    }

    /**
     * An entry of the main menu (a main entry, or a tab among its siblings) dragged or moved with its arrows in the page:
     * saved, the preview renewed — the keyboard stays on the arrow; an open menu panel shows the new order.
     */
    async _moveMenuEntry({ from, before, step }) {
        try {
            const items = await loadMenu(MENU.MAIN);
            const at = moveBranchBefore(items, from, before);
            if (at < 0) {
                return;
            }
            await saveMenu(MENU.MAIN, forSaving(MENU.MAIN, items));
            if (this.state.menuEdit?.menu === MENU.MAIN) {
                const entry = items.find(item => item.pageId === this.pageId);
                this._set({ menuEdit: { ...this.state.menuEdit, items, entry } });
            }
            await this._refreshPreview();
            if (step) {
                this.frameEditor?.focusMenuMove(at, step);
            }
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    /** "+ Seite" at the end of the main menu: a new page, an entry of the menu right away — and open to be filled in. */
    async _newMenuPage() {
        const created = await newPageDialog({ language: this.state.site.defaultLanguage });
        if (created) {
            await this._openPage(created.id);
        }
    }

    /** A new page below this page's entry (the dialog adds it to the menu); this page stays open. */
    async _newSubPage() {
        const { menu, items, entry } = this.state.menuEdit;
        const created = await newPageDialog({ language: this.state.site.defaultLanguage, menuParent: items.indexOf(entry) });
        if (created) {
            this._set({ message: get('pages.new.done', { title: created.translations[this.state.site.defaultLanguage]?.title ?? '' }) });
            await this._openMenuEntry(menu);
            await this._refreshPreview();
        }
    }

    /**
     * "+ New post" in the latest-posts component: the post is created (a draft), joins the chosen posts when they are
     * chosen by hand, and opens in the editor — the back arrow leads here again.
     */
    async _newPost(block) {
        const created = await newPageDialog({ language: this.state.site.defaultLanguage, type: PAGE_TYPE.POST });
        if (!created) {
            return;
        }
        block.data = block.data ?? {};
        if (block.data.selection === 'chosen') {
            block.data.posts = [...(block.data.posts ?? []), created.id];
        }
        this._dirty = true;
        await this._saveNow();
        Router.go(`/admin/pages/${created.id}`);
    }

    /** An option changed in the page itself, e.g. the image width dragged with its handle. */
    async _onOption(blockId, name, value) {
        const block = this.state.page.content.blocks.find(candidate => candidate.id === blockId);
        block.options = { ...(block.options ?? {}), [name]: value };
        const onHandle = this.frameEditor?.doc?.activeElement?.classList.contains('cayu-edit-resize');
        await this._saveAndRefresh();
        this.triggerViewUpdate();
        if (onHandle) {
            this.frameEditor?.focusResize(blockId);
        }
    }

    /** A component dragged to another place in the page. */
    async _onMove(blockId, insertAt) {
        const blocks = this.state.page.content.blocks;
        if (moveBlockTo(blocks, blocks.findIndex(block => block.id === blockId), insertAt)) {
            await this._saveAndRefresh();
            this.frameEditor?.scrollTo(blockId);
        }
    }

    /** An icon clicked in the page: the choice of icons, the chosen one (or none) saved at once. */
    async _chooseIcon(block, path) {
        const schema = this.state.schemas[block.type];
        const current = readValue(block, schema, path, this.state.view);
        const name = await iconDialog({ set: this.state.icons, current });
        if (name !== null) {
            writeValue(block, schema, path, this.state.view, name || null);
            await this._saveAndRefresh();
            this.triggerViewUpdate();
        }
    }

    /** Where a link leads: a page of the website or an address, chosen in a dialog. */
    async _chooseLink(block, path) {
        const schema = this.state.schemas[block.type];
        const value = await this._linkTarget(readValue(block, schema, path, this.state.view), !fieldSchema(schema, path)?.required);
        if (value !== null) {
            writeValue(block, schema, path, this.state.view, value || null);
            await this._saveAndRefresh();
            this.triggerViewUpdate();
        }
    }

    /** A link in formatted text: the same dialog as for buttons, in the language of the text. */
    _richTextLink(current) {
        const { pages, site, homePageId, view } = this.state;
        return richTextLinkDialog({ current, pages, language: site.defaultLanguage, viewLanguage: baseLanguage(view),
            pathOf: (page) => publicPath(page, site.defaultLanguage, homePageId) });
    }

    /** The dialog for a link target: the value to store, '' when removed, null when cancelled. */
    _linkTarget(current, removable) {
        const { pages, site, homePageId } = this.state;
        // phone and mail may be the website's own (of its main address): the button follows when they change
        const main = (this.state.addresses ?? []).find(address => address.main);
        return linkTargetDialog({ current, pages, removable, language: site.defaultLanguage,
            pathOf: (page) => publicPath(page, site.defaultLanguage, homePageId),
            website: { phone: main?.phone ?? null, email: main?.email ?? null } });
    }

    /** Opens the chooser for the field's kind of media (image, video, subtitles); a map is made from the address. */
    async _chooseImage(block, path) {
        const schema = this.state.schemas[block.type];
        const kind = fieldSchema(schema, path)?.accept ?? MEDIA_KIND.IMAGE;
        if (kind === MEDIA_KIND.MAP) {
            await this._createMap(block, path);
            return;
        }
        const mediaId = await pickMedia({ language: this.state.site.defaultLanguage, kind });
        if (mediaId) {
            writeValue(block, schema, path, this.state.view, mediaId);
            // a section chosen in the old image does not fit the new one
            for (const part of Object.values(CROP_FIELD)) {
                if (fieldSchema(schema, path + part)) {
                    writeValue(block, schema, path + part, this.state.view, null);
                }
            }
            // names of newly uploaded media for the side panel
            this.state.media = await loadMedia();
            await this._saveAndRefresh();
            this.triggerViewUpdate();
        }
    }

    // ── Versions ──────────────────────────────────────────────────────────────

    _toggleVersions() {
        if (this.state.panel === 'versions') {
            this._closePanel();
            return;
        }
        this._set({ panel: 'versions', selectedId: null, revisions: null });
        this._loadRevisions();
    }

    async _loadRevisions() {
        try {
            this._set({ revisions: await loadRevisions(this.state.page.id) });
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    /** The current view if the version has it, else its first (a view may have been added later). */
    _revisionView(revision) {
        const views = Object.keys(revision.titles);
        return views.includes(this.state.view) ? this.state.view
            : views.includes(this.state.site.defaultLanguage) ? this.state.site.defaultLanguage : views[0];
    }

    async _viewRevision(revision) {
        await this._saveNow();
        this._set({ viewing: revision, message: null });
        await this._refreshPreview();
        this.querySelector('.cayu-editor__revision-text')?.focus();
    }

    async _backToCurrent() {
        this._set({ viewing: null });
        await this._refreshPreview();
    }

    async _restore() {
        const { viewing, page } = this.state;
        const date = formatDateTime(viewing.dateModified);
        if (!await confirmDialog({ title: get('editor.versions.restoreTitle'), text: get('editor.versions.restoreText', { date }),
            confirmLabel: get('editor.versions.restoreConfirm') })) {
            return;
        }
        await this._saveNow();
        try {
            const restored = await restoreRevision(page.id, viewing.id);
            const view = restored.translations[this.state.view] ? this.state.view : this._revisionView(viewing);
            this._set({ page: restored, view, viewing: null, error: null, message: get('editor.versions.restored', { date }) });
            await this._loadRevisions();
            await this._refreshPreview();
        } catch (err) {
            this._set({ error: errorText(err), message: null });
        }
    }

    /** Leaves an earlier version (if one is shown) and applies the changes, e.g. another panel. */
    _backToCurrentWith(changes) {
        const wasViewing = this.state.viewing;
        this._set({ ...changes, viewing: null });
        if (wasViewing) {
            this._refreshPreview();
        }
    }

    _closePanel() {
        this._backToCurrentWith({ panel: null, selectedId: null });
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
            this._set({ error: errorText(err), message: null });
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
            block.data.mapAddress = address;
            this.state.media = await loadMedia();
            this._set({ message: get('editor.mapCreated') });
            await this._saveAndRefresh();
            this.triggerViewUpdate();
        } catch (err) {
            this._set({ error: errorText(err), message: null });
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
            this.state.view = pageViews(page, this.state.site)[0];
        }
        await this._saveAndRefresh();
    }

    /** Pages that are not online (this one included) — their menu entries are marked in the preview. */
    _draftPages() {
        const drafts = new Set(this.state.pages.filter(page => page.status === PAGE_STATUS.DRAFT).map(page => page.id));
        if (this.state.page.status === PAGE_STATUS.DRAFT) {
            drafts.add(this.state.page.id);
        } else {
            drafts.delete(this.state.page.id);
        }
        return drafts;
    }

    /**
     * "Von der Website nehmen" in the menu panel: this page (as in the toolbar), or one of the pages below its entry —
     * it stays a draft and in the menu; the panel and the preview show it at once.
     */
    async _unpublishFromMenu(menu, pageId) {
        if (pageId === this.pageId) {
            // the panel follows the page's state by itself
            await this._unpublish();
            return;
        }
        try {
            const unpublished = await unpublishPage(pageId);
            const title = unpublished.translations[this.state.site.defaultLanguage]?.title ?? '';
            this._set({ message: get('editor.unpublished', { title }), error: null });
            await this._openMenuEntry(menu);
            await this._refreshPreview();
        } catch (err) {
            this._set({ error: errorText(err), message: null });
        }
    }

    /** Takes the page off the website for a while — it stays as a draft, publishing brings it back. */
    async _unpublish() {
        await this._saveNow();
        if (this.state.status === 'error') {
            return;
        }
        try {
            const unpublished = await unpublishPage(this.state.page.id);
            Object.assign(this.state.page, {
                status: unpublished.status,
                views: unpublished.views,
                unpublishedChanges: unpublished.unpublishedChanges,
                version: unpublished.version,
            });
            const title = unpublished.translations[this.state.site.defaultLanguage]?.title ?? '';
            this._set({ message: get('editor.unpublished', { title }), error: null });
            await this._refreshPreview();
        } catch (err) {
            this._set({ error: errorText(err), message: null });
        }
    }

    async _publish() {
        await this._saveNow();
        if (this.state.status === 'error') {
            return;
        }
        // accessibility hints first — only hints: publishing anyway stays possible; the AI check is offered, never forced
        const groups = await this._hintsBeforePublishing();
        const { ai } = this.state;
        if (groups.length > 0 || ai.enabled) {
            const choice = await publishCheckDialog(groups, ai);
            if (choice === null) {
                return;
            }
            if (choice === 'ai') {
                const views = pageViews(this.state.page, this.state.site).filter(view => this.state.page.translations[view]);
                const result = await aiCheckDialog({ pageId: this.state.page.id, views, status: ai, publishing: true });
                if (result !== 'publish') {
                    if (result?.blockId) {
                        await this._showBlock(result.view, result.blockId);
                    }
                    return;
                }
            } else if (choice !== 'publish') {
                await this._showBlock(choice.view, choice.hint.blockId);
                return;
            }
        }
        try {
            const published = await publishPage(this.state.page.id);
            // publishing changed the page on the server: its version too — the next save must send the new one
            Object.assign(this.state.page, {
                status: published.status,
                views: published.views,
                unpublishedChanges: published.unpublishedChanges,
                version: published.version,
            });
            // languages switched off for the site are not mentioned — they never go online
            const shown = pageViews(this.state.page, this.state.site).filter(view => published.views[view]);
            const online = shown.filter(view => published.views[view].published).map(view => this._viewLabel(view));
            const offline = shown.filter(view => !published.views[view].published)
                .map(view => `${this._viewLabel(view)} (${get('views.missing', { count: published.views[view].missing.length })})`);
            this._set({
                message: offline.length
                    ? get('editor.publishedPartly', { online: online.join(', '), offline: offline.join(', ') })
                    : get('editor.published', { online: online.join(', ') }),
                error: null,
            });
        } catch (err) {
            this._set({ error: errorText(err), message: null });
        }
    }

    /** The AI's view of this view of the page — saved first, so it sees what is on the screen. */
    async _checkWithAi() {
        await this._saveNow();
        if (this.state.status === 'error') {
            return;
        }
        const { page, view, ai } = this.state;
        const result = await aiCheckDialog({ pageId: page.id, views: [view], status: ai });
        if (result?.blockId) {
            await this._showBlock(result.view, result.blockId);
        }
    }

    /** The hints of every view of the page that goes online; none if the check is not reachable — it never blocks. */
    async _hintsBeforePublishing() {
        const { page, site } = this.state;
        const views = pageViews(page, site).filter(view => page.translations[view]);
        try {
            const found = await Promise.all(views.map(view => loadPageHints(page.id, view)));
            return views.map((view, index) => ({ view, hints: found[index] })).filter(group => group.hints.length > 0);
        } catch {
            return [];
        }
    }

    /** A block in a view, selected with its settings beside it — from a hint of the dialog or the overview. */
    async _showBlock(view, blockId) {
        if (view !== this.state.view) {
            await this._switchView(view);
        }
        if (this.state.page.content.blocks.some(block => block.id === blockId)) {
            this._set({ panel: 'block', selectedId: blockId });
            this.frameEditor?.scrollTo(blockId);
        }
    }

    // ── View ──────────────────────────────────────────────────────────────────

    _statusText() {
        return get(`editor.status.${this.state.status}`);
    }

    _panel() {
        const { panel, page, site, view, schemas, selectedId } = this.state;
        if (panel === 'versions') {
            return html`
                <h2 class="cayu-panel__title" tabindex="-1">${get('editor.versions.button')}</h2>
                ${versionsPanel({ revisions: this.state.revisions, viewingId: this.state.viewing?.id,
                    onView: (revision) => this._viewRevision(revision) })}`;
        }
        if (panel === 'menu' && this.state.menuEdit) {
            const { menu, items, entry, pages } = this.state.menuEdit;
            const name = entry.labels[view] || entry.labels[site.defaultLanguage] || Object.values(entry.labels)[0] || '';
            return html`
                <h2 class="cayu-panel__title" tabindex="-1">${get('editor.menuEntry.title', { name })}</h2>
                ${menuEntryPanel({
                    menu, items, entry, pages, site, icons: this.state.icons, viewLabel: (languageView) => this._viewLabel(languageView),
                    // the main menu at the side stands one below the other (its entries and their sub entries); else side by side
                    vertical: menu === MENU.MAIN && this.frameEditor?.isMenuAtTheSide() === true,
                    pageOnline: this.state.page.status === PAGE_STATUS.PUBLISHED,
                    onUnpublish: (pageId) => this._unpublishFromMenu(menu, pageId),
                    onChange: (mutate, removed) => this._changeMenu(mutate, removed),
                    onAddSub: (pageId) => this._addSubEntry(pageId),
                    onNewSubPage: () => this._newSubPage(),
                    onWholeMenu: () => this._saveNow().then(() => Router.go('/admin/menu')),
                })}`;
        }
        if (panel === 'page') {
            return html`
                <h2 class="cayu-panel__title" tabindex="-1">${get('editor.pageSettings')}</h2>
                ${pagePanel({
                    page, site, view, viewLabel: (languageView) => this._viewLabel(languageView),
                    onChange: () => this._saveAndRefresh(),
                    onAddView: (languageView) => this._addView(languageView),
                    onRemoveView: (languageView) => this._removeView(languageView),
                    onSaveTemplate: () => this._saveAsTemplate(),
                })}`;
        }
        const block = page.content.blocks.find(candidate => candidate.id === selectedId);
        if (panel === 'block' && block && schemas[block.type]) {
            return html`
                <h2 class="cayu-panel__title" tabindex="-1">${get(`components.${block.type}`)}</h2>
                ${blockPanel(this._blockContext(block, () => this._saveAndRefresh().then(() => this.triggerViewUpdate())))}`;
        }
        return '';
    }

    /**
     * "Publish" in the colour and words of the page's state — whoever forgot sees at once whether the page is online: a draft
     * or changes not online yet (warning colour), online as it is (success colour). Not by the colour alone (WCAG 1.4.1).
     */
    _publishButton(page, viewing) {
        let state = 'online';
        if (page.status === PAGE_STATUS.DRAFT) {
            state = 'draft';
        } else if (page.unpublishedChanges) {
            state = 'changed';
        }
        const look = state === 'online' ? 'pf-btn--success' : 'pf-btn--warning';
        return html`
            <button type="button" class="pf-btn ${look}" ?disabled="${viewing}" title="${get(`editor.publishState.${state}.hint`)}"
                @click="${() => this._publish()}">${state === 'online' ? icon('check') : ''} ${get(`editor.publishState.${state}.label`)}</button>`;
    }

    /** Whether the side panel of a block would show anything (the ⚙ is left out otherwise). */
    _hasPanel(blockId) {
        const block = this.state.page.content.blocks.find(candidate => candidate.id === blockId);
        if (!block || !this.state.schemas[block.type]) {
            return false;
        }
        return hasPanel(this._blockContext(block, () => {}));
    }

    /**
     * What the controls of a block need (side panel, dialog of a list entry): its schema and view, what is edited in the
     * page itself (texts, stars, list entries), the media, forms, icons and posts to choose from.
     */
    _blockContext(block, onChange) {
        const { schemas, view, site } = this.state;
        const doc = this.frameEditor?.doc;
        const inside = (selector) => [...(doc?.querySelectorAll(`[data-cayu-block="${block.id}"] ${selector}`) ?? [])];
        const inlinePaths = new Set(inside(':is([data-cayu-field], [data-cayu-rating], [data-cayu-link])')
            .flatMap(element => [element.dataset.cayuField, element.dataset.cayuRating, element.dataset.cayuLink].filter(Boolean)));
        const itemLists = new Set(inside(':is([data-cayu-item-add], [data-cayu-entry-add])')
            .map(element => element.dataset.cayuItemAdd ?? element.dataset.cayuEntryAdd));
        const entryLists = new Set(inside('[data-cayu-entry-add]').map(element => element.dataset.cayuEntryAdd));
        return {
            block, schema: schemas[block.type], view, inlinePaths, itemLists, entryLists, forms: this.state.forms, media: this.state.media,
            notices: this._notices().filter(notice => notice.blockId === block.id).map(notice => notice.text),
            onChooseImage: (path) => this._chooseImage(block, path),
            onChooseLink: (current, removable) => this._linkTarget(current, removable),
            pages: this.state.pages,
            pathOf: (page) => publicPath(page, site.defaultLanguage, this.state.homePageId),
            icons: this.state.icons,
            posts: this.state.posts,
            language: site.defaultLanguage,
            onNewPost: () => this._newPost(block),
            addresses: this.state.addresses,
            onAddressChange: (address, field, value) => this._onAddressChange(address, field, value),
            onAddressNew: () => this._newAddress(block),
            onAddressDelete: (address) => this._deleteAddress(block, address),
            easyEnabled: (site.easyLanguages ?? []).length > 0,
            onChange,
        };
    }

    // ── Addresses ─────────────────────────────────────────────────────────────

    /** A field of an address typed in the side panel: saved for the whole website — every page that shows it has it at once. */
    async _onAddressChange(address, field, value) {
        const values = Object.fromEntries(ADDRESS_FIELDS.map(name => [name, address[name] ?? '']));
        values[field] = value.trim();
        try {
            await saveAddress(address.id, values);
            this._set({ error: null });
            await this._refreshPreview();
        } catch (err) {
            this._set({ error: errorText(err) });
        }
        this.triggerViewUpdate();
    }

    /** "+ New address": an empty one, shown by this contact box — the cursor goes into its name. */
    async _newAddress(block) {
        try {
            const created = await createAddress({ name: '' });
            block.data = block.data ?? {};
            if (created.main) {
                delete block.data.address;
            } else {
                block.data.address = created.id;
            }
            await this._saveAndRefresh();
            this.triggerViewUpdate();
            this.querySelector(`#cayu-field-${block.id}-address-name`)?.focus();
        } catch (err) {
            this._set({ error: errorText(err) });
        }
    }

    /**
     * Deletes an address this contact box shows — only if no other page shows it; this box shows the main address then.
     * If the website still shows it somewhere (also in what is online), it stays and the box keeps it.
     */
    async _deleteAddress(block, address) {
        const others = (address.pages ?? []).filter(pageId => pageId !== this.state.page.id)
            .map(pageId => this.state.pages.find(page => page.id === pageId))
            .filter(Boolean)
            .map(page => pageTitle(page, this.state.site.defaultLanguage));
        if (others.length) {
            this._set({ error: get('editor.address.stillShown', { pages: others.join(', ') }) });
            return;
        }
        if (!await confirmDialog({ title: get('editor.address.deleteTitle'), text: get('editor.address.deleteText', { name: address.name ?? '' }),
            confirmLabel: get('editor.address.delete'), danger: true })) {
            return;
        }
        block.data = block.data ?? {};
        const before = block.data.address;
        delete block.data.address;
        await this._saveAndRefresh();
        try {
            await deleteAddress(address.id);
            this._set({ error: null });
            await this._refreshPreview();
        } catch (err) {
            block.data.address = before;
            await this._saveAndRefresh();
            this._set({ error: errorText(err) });
        }
        this.triggerViewUpdate();
    }

    /**
     * An entry whose texts are typed in the page (a question of the FAQ): added empty — the cursor goes into it —,
     * moved, or removed (after asking, when it has texts).
     */
    async _changeEntry(block, action, path) {
        block.data = block.data ?? {};
        if (action === 'entry-add') {
            // an entry that is nothing without its picture (gallery): the picture is chosen first
            const entry = await this._newEntry(block, path);
            if (!entry) {
                return;
            }
            block.data[path] = [...(block.data[path] ?? []), entry];
            await this._saveAndRefresh();
            this.frameEditor?.focusEntry(block.id, `${path}[${block.data[path].length - 1}]`);
            return;
        }
        const [, list, position] = path.match(/^(\w+)\[(\d+)\]$/);
        const entries = block.data[list];
        const index = Number(position);
        if (action === 'entry-remove') {
            const empty = Object.values(entries[index] ?? {}).every(value => value == null || value === ''
                || (typeof value === 'object' && Object.values(value).every(text => !text)));
            if (!empty && !await confirmDialog({ title: get(`editor.inlineEntry.${block.type}.removeTitle`),
                text: get(`editor.inlineEntry.${block.type}.removeText`),
                confirmLabel: get('editor.inlineEntry.removeConfirm') })) {
                return;
            }
            entries.splice(index, 1);
        } else {
            const to = action === 'entry-up' ? index - 1 : index + 1;
            entries.splice(to, 0, entries.splice(index, 1)[0]);
        }
        await this._saveAndRefresh();
    }

    /** A new entry of a list: empty — or, when it needs a picture, with the one chosen (null when cancelled). */
    async _newEntry(block, list) {
        const fields = this.state.schemas[block.type].fields[list].fields ?? {};
        const picture = Object.entries(fields).find(([, field]) => field.kind === FIELD_KIND.MEDIA && field.required);
        if (!picture) {
            return {};
        }
        const [name, field] = picture;
        const mediaId = await pickMedia({ language: this.state.site.defaultLanguage, kind: field.accept ?? 'image' });
        if (!mediaId) {
            return null;
        }
        // names of newly uploaded media for the side panel
        this.state.media = await loadMedia();
        return { [name]: mediaId };
    }

    /**
     * A list entry clicked in the page (or just added): its fields in a dialog, saved when it closes; "Remove" — or
     * leaving a new one empty — removes it.
     */
    async _editItem(block, list, index, added) {
        let rerender = () => {};
        const context = this._blockContext(block, () => { this._dirty = true; rerender(); });
        const result = await itemDialog({
            title: get(`editor.item.title.${list}`),
            renderFields: (draw) => {
                rerender = draw;
                return itemFields(context, list, index);
            },
        });
        const entries = block.data[list];
        const empty = Object.values(entries[index] ?? {}).every(value => value == null || value === '');
        if (result === 'removed' || (added && empty)) {
            entries.splice(index, 1);
        }
        this._dirty = true;
        await this._saveAndRefresh();
        this.triggerViewUpdate();
    }

    view() {
        const { loading, page, site, view, panel, message, error, status, viewing } = this.state;
        if (loading) {
            return spinner();
        }
        if (!page) {
            return html`<div class="pf-page">${errorBanner(error)}</div>`;
        }
        const title = pageTitle(page, site.defaultLanguage);
        const views = pageViews(page, site);
        return html`
            <div class="cayu-editor">
                <header class="cayu-editor__bar">
                    <a class="pf-icon-btn" href="/admin/pages" aria-label="${get('editor.back')}" title="${get('editor.back')}">
                        ${icon('arrow-left')}
                    </a>
                    <h1 class="cayu-editor__title">${title}</h1>
                    <div class="cayu-editor__views" role="group" aria-label="${get('editor.viewSwitch')}">
                        ${views.map(languageView => html`
                            <button type="button" class="pf-chip ${languageView === view ? 'pf-chip--selected' : ''}" aria-pressed="${languageView === view}"
                                title="${page.views[languageView]?.missing.length ? get(page.views[languageView].missing.length === 1 ? 'editor.missingHintOne' : 'editor.missingHint',
                                    { count: page.views[languageView].missing.length }) : nothing}"
                                @click="${() => languageView !== view && this._switchView(languageView)}">
                                ${this._viewLabel(languageView)}
                                ${page.views[languageView]?.missing.length ? html`<span class="cayu-editor__missing">${page.views[languageView].missing.length}<span class="pf-visually-hidden"> ${get('editor.missingTexts')}</span></span>` : ''}
                            </button>`)}
                    </div>
                    <span class="cayu-editor__status cayu-editor__status--${status}" role="status">${this._statusText()}</span>
                    <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${viewing}"
                        @click="${() => this._insert(page.content.blocks.length)}">
                        ${icon('plus')} ${get('editor.addComponent')}
                    </button>
                    <button type="button" class="pf-btn pf-btn--text" aria-pressed="${panel === 'page'}"
                        @click="${() => panel === 'page' ? this._closePanel() : this._backToCurrentWith({ panel: 'page' })}">
                        ${icon('settings')} ${get('editor.pageSettings')}
                    </button>
                    <button type="button" class="pf-btn pf-btn--text" aria-pressed="${panel === 'versions'}"
                        @click="${() => this._toggleVersions()}">
                        ${icon('arrow-back-up')} ${get('editor.versions.button')}
                    </button>
                    ${this.state.ai.enabled ? html`
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${viewing}"
                            @click="${() => this._checkWithAi()}">${icon('accessible')} ${get('accessibility.ai.check')}</button>` : ''}
                    ${page.status === PAGE_STATUS.PUBLISHED ? html`
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${viewing}"
                            @click="${() => this._unpublish()}">${icon('arrow-back-up')} ${get('editor.unpublish')}</button>` : ''}
                    ${this._publishButton(page, viewing)}
                </header>
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}
                ${viewing ? html`
                    <div class="pf-banner pf-banner--info pf-banner--action">
                        <span class="pf-banner__text cayu-editor__revision-text" tabindex="-1">
                            ${get('editor.versions.viewing', { date: formatDateTime(viewing.dateModified) })}
                        </span>
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => this._backToCurrent()}">
                            ${get('editor.versions.backToCurrent')}
                        </button>
                        <button type="button" class="pf-btn pf-btn--filled" @click="${() => this._restore()}">
                            ${icon('arrow-back-up')} ${get('editor.versions.restore')}
                        </button>
                    </div>` : ''}
                <div class="cayu-editor__body">
                    <iframe class="cayu-editor__frame" title="${get('editor.previewTitle', { title, view: this._viewLabel(view) })}"></iframe>
                    ${panel ? html`
                        <aside class="cayu-editor__panel" aria-label="${get('editor.panel')}">
                            <button type="button" class="pf-icon-btn cayu-editor__panel-close" aria-label="${get('editor.closePanel')}"
                                @click="${() => this._closePanel()}">${icon('x')}</button>
                            ${this._panel()}
                        </aside>` : ''}
                </div>
            </div>
        `;
    }
}

customElements.define('cayu-editor-page', EditorPage);

/** The posts among all pages, newest first (by post date, else last change) — to choose from in latest posts. */
function postsOf(pages) {
    const date = (post) => post.postDate ?? post.dateModified ?? '';
    return pages.filter(page => page.type === PAGE_TYPE.POST).sort((first, second) => date(second).localeCompare(date(first)));
}
