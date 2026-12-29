import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import store from '../../../store/Store.js';
import { pageTitle, pageViews } from '../../../shared/utils/views.js';
import { isAdmin } from '../../../shared/session.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { UnsavedGuard } from '../../../shared/components/UnsavedGuard.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import '../../events/boundary/EventDialog.js';
import '../../pinboard/boundary/PinboardNoteDialog.js';
import { loadPreview, loadRevisionPreview } from '../../pages/control/PageControl.js';
import { PAGE_STATUS } from '../../../shared/contracts.js';
import { loadHints, openEditor, refreshAddresses, saveSiteName } from '../control/EditorRequests.js';
import { loadVersions } from '../control/EditorPageRequests.js';
import { edited, hasUnsaved, saveNow } from '../control/EditorSaving.js';
import { blockOf, draftPages, missingViews, publishState, revisionView } from '../entity/EditorDraft.js';
import { blockValueChanged, editorRefused, initialState, pageFieldTyped, postDateChosen } from '../entity/EditorSlice.js';
import { elementAt, focusPath } from './frame/FocusPath.js';
import { LatestDraw } from './frame/LatestDraw.js';
import { hasPanel } from './BlockPanel.js';
import { FrameEditor } from './frame/FrameEditor.js';
import { dragOption, dropBlock, insertBlock, onAction, richTextLink } from './EditorActions.js';
import { blockContext, notices, viewLabel } from './EditorItems.js';
import { menuLabelTyped } from './EditorMenu.js';
import { addView, backToCurrent, checkWithAi, closePanel, discard, handIn, openPanel, publish, restore, showBlock, switchView, toggleVersions,
    publishFooter, unpublish } from './EditorPublishing.js';
import { handsIn, mayReject, mayChangeLive, rejectOpened } from '../../review/entity/ReviewSlice.js';
import '../../review/boundary/PageReview.js';
import { registerEditor, saveAndRefresh, unregisterEditor } from './EditorHost.js';
import './EditorPanels.js';
import './EditorFooter.js';

/** How long after typing the name of the website stops it is saved (milliseconds). */
const SITE_TEXT_DELAY = 600;

/** The panel element for each kind of panel beside the page. */
const PANELS = {
    block: html`<cayu-editor-block-panel></cayu-editor-block-panel>`,
    page: html`<cayu-editor-page-panel></cayu-editor-page-panel>`,
    menu: html`<cayu-editor-menu-panel></cayu-editor-menu-panel>`,
    versions: html`<cayu-editor-versions-panel></cayu-editor-versions-panel>`,
    footer: html`<cayu-editor-footer-panel></cayu-editor-footer-panel>`,
};

/**
 * Editor of one page: the page as it looks on the website (iframe with the real theme), texts edited directly in it
 * (FrameEditor), a view switcher (DE | DE Leicht | EN), a panel beside it for the chosen component, the page, its menu
 * entry or its versions (EditorPanels.js). The draft is in the store (EditorSlice.js) and saved a moment after each
 * change; publishing is a separate step. Earlier versions are shown read-only in the same frame and can be restored.
 */
class EditorPage extends BaseElement {
    constructor() {
        super();
        this._guard = new UnsavedGuard(hasUnsaved);
        this._draws = new LatestDraw();
    }

    extractState(state) {
        return { ...state.editor, site: state.site.site, review: state.review.page, eventDialog: state.events.dialog,
            noteDialog: state.pinboard.dialog };
    }

    /** Vaadin Router lifecycle: the page id from /admin/pages/:id */
    onBeforeEnter(location) {
        this.pageId = location.params.id;
    }

    /** Vaadin Router: the draft saves itself, so there is only something to ask when that does not work. */
    async onBeforeLeave(_location, commands) {
        if (!hasUnsaved() || await saveNow()) {
            return undefined;
        }
        return this._guard.beforeLeave(commands);
    }

    connectedCallback() {
        registerEditor(this);
        super.connectedCallback();
        this._guard.start();
        // CaYu was updated: what is not saved yet is saved before the admin reloads
        this._onBeforeReload = (event) => {
            if (hasUnsaved()) {
                event.detail.wait(saveNow());
            }
        };
        window.addEventListener('cayu-before-reload', this._onBeforeReload);
        // the dates, the AI check and the review state come with the page (openEditor): one request instead of many (ticket #47)
        this._open();
    }

    disconnectedCallback() {
        this._guard.stop();
        this._draws.stop();
        window.removeEventListener('cayu-before-reload', this._onBeforeReload);
        this._saveBeforeLeaving();
        unregisterEditor(this);
        super.disconnectedCallback();
    }

    /** Saved while the store still holds the page; another one is only loaded after it (openEditor). */
    _saveBeforeLeaving() {
        if (hasUnsaved()) {
            saveNow();
        }
    }

    async _open() {
        // the router may put the next page in before it takes the last one out
        this._saveBeforeLeaving();
        // opened from a hint of the overview: its view and block (?view=de&block=b1)
        const params = new URLSearchParams(location.search);
        // no save yet: the preview drawn below marks the page and loads its hints — not afterViewUpdate a second time
        this._markedAt = initialState.savedAt;
        const opened = await store.dispatch(openEditor({ pageId: this.pageId, askedView: params.get('view') }));
        if (opened.error) {
            return;
        }
        // the frame is drawn with the store's next change: it must be there to show the page
        this.triggerViewUpdate();
        // the addresses just came with the page
        await this.refreshPreview({ addresses: false });
        if (params.get('block')) {
            await showBlock(this.state.view, params.get('block'));
        }
    }

    /** After a save: the marks of missing texts and notes anew, the hints of the view, the versions if they are shown. */
    afterViewUpdate() {
        const { savedAt, page, view, panel } = this.state;
        // switched from another page: until openEditor answers, the store still holds that one — its hints are not wanted here
        if (page?.id !== this.pageId || savedAt === this._markedAt) {
            return;
        }
        this._markedAt = savedAt;
        this.frameEditor?.markMissing(page.views[view]?.missing);
        this.frameEditor?.markNotices(notices());
        this._loadHints();
        if (panel === 'versions') {
            store.dispatch(loadVersions(page.id));
        }
    }

    /** The accessibility hints of this view: they mark their blocks. Never in the way of editing. */
    async _loadHints() {
        const { page, view } = this.state;
        const loaded = await store.dispatch(loadHints({ pageId: page.id, view }));
        if (!loaded.error) {
            this.frameEditor?.markNotices(notices());
        }
    }

    /** The preview drawn anew: the draft in the view shown — or an earlier version, only to look at. Resolves once the newest one is shown. */
    refreshPreview({ addresses: reloadAddresses = true } = {}) {
        return this._draws.start((isLatest) => this._drawPreview(isLatest, reloadAddresses));
    }

    async _drawPreview(isLatest, reloadAddresses) {
        const frame = this.querySelector('.cayu-editor__frame');
        if (!frame) {
            return;
        }
        const scrollY = frame.contentWindow?.scrollY ?? 0;
        const { viewing, page, view } = store.getState().editor;
        const { site } = store.getState().site;
        // the addresses too: which pages show them changes with every save
        const addresses = reloadAddresses ? store.dispatch(refreshAddresses()) : null;
        let htmlText = null;
        try {
            htmlText = viewing
                ? await loadRevisionPreview(page.id, viewing.id, revisionView(viewing, view, site.defaultLanguage))
                : await loadPreview(page.id, view);
        } catch (err) {
            if (isLatest()) {
                store.dispatch(editorRefused(errorInfo(err, 'errors.load')));
            }
            return;
        }
        if (!isLatest()) {
            return;
        }
        // the keyboard stays where it is: arrow keys right after dragging must not lose it to the new preview — asked only now, it was loading meanwhile
        const focused = focusPath(frame.contentDocument);
        await new Promise((resolve) => {
            // not onload: a newer one would take it away, and whoever waits for this one would wait for ever
            frame.addEventListener('load', resolve, { once: true });
            frame.srcdoc = htmlText;
        });
        await addresses;
        if (!isLatest()) {
            return;
        }
        if (viewing) {
            // an earlier version is only looked at
            this.frameEditor = null;
            FrameEditor.stayInPreview(frame.contentDocument);
            frame.contentWindow.scrollTo(0, scrollY);
            return;
        }
        this._attach(frame);
        frame.contentWindow.scrollTo(0, scrollY);
        if (focused) {
            elementAt(frame.contentDocument, focused)?.focus();
        }
        this._loadHints();
        // the menu panel says left/right or up/down by how the preview shows the menu
        this.triggerViewUpdate();
    }

    /** The preview made editable; what is done in it goes into the draft. */
    _attach(frame) {
        const { page, view, schemas, forms } = store.getState().editor;
        this.frameEditor = new FrameEditor(frame, {
            schemas, view, forms,
            blocks: () => store.getState().editor.page.content.blocks,
            footerBlocks: () => store.getState().editor.footer?.content.blocks ?? [],
            missing: page.views[view]?.missing,
            notices: notices(),
            drafts: draftPages(store.getState().pages.list, page),
            label: (key, values) => get(key, values),
            onChange: (blockId, path, value) => edited(blockValueChanged({ blockId, path, value, view })),
            onAction: (action, blockId, path) => onAction(action, blockId, path),
            onMove: (blockId, insertAt) => dropBlock(blockId, insertAt),
            onOption: (blockId, name, value) => dragOption(blockId, name, value),
            onPageField: (name, value) => edited(pageFieldTyped({ name, value, view })),
            onPageDate: (iso) => {
                store.dispatch(postDateChosen({ iso }));
                saveAndRefresh();
            },
            onSiteName: (name) => this._later('_siteTimer', () => store.dispatch(saveSiteName(name))),
            onMenuLabel: (menu, text) => menuLabelTyped(menu, text, view),
            onLink: (current) => richTextLink(current),
            hasPanel: (blockId) => this._hasPanel(blockId),
            pageId: page.id,
            // the entry of this page in a menu is edited beside it — the menus are the admins'
            menu: isAdmin(),
        });
        this.frameEditor.attach();
    }

    /** A text of the website typed in the page: saved a moment after typing stops (it applies to every page). */
    _later(timer, save) {
        clearTimeout(this[timer]);
        this[timer] = setTimeout(save, SITE_TEXT_DELAY);
    }

    /** Whether the side panel of a block would show anything (the ⚙ is left out otherwise). */
    _hasPanel(blockId) {
        const { page, footer, schemas } = store.getState().editor;
        const block = blockOf(page, blockId, footer);
        if (!block || !schemas[block.type]) {
            return false;
        }
        return hasPanel(blockContext(blockId, () => {}));
    }

    /**
     * "Publish" in the colour and words of the page's state — whoever forgot sees at once whether the page is online: a draft
     * or changes not online yet (warning colour), online as it is (success colour). Not by the colour alone (WCAG 1.4.1).
     */
    _publishButton(page, viewing) {
        const { review } = this.state;
        // four-eyes principle on and the person may not publish this page: handed in instead (ticket #8)
        if (handsIn(review)) {
            return html`
                <button type="button" class="pf-btn pf-btn--filled" ?disabled="${viewing}" @click="${() => handIn()}">${get('review.submit')}</button>`;
        }
        const state = publishState(page);
        const look = state === 'online' ? 'pf-btn--success' : 'pf-btn--warning';
        return html`
            <button type="button" class="pf-btn ${look}" ?disabled="${viewing}" title="${get(`editor.publishState.${state}.hint`)}"
                @click="${() => publish()}">${state === 'online' ? icon('check') : ''} ${get(`editor.publishState.${state}.label`)}</button>`;
    }

    /**
     * The view switcher: each view of the page, with how many texts are still missing in it — and the views of the website
     * the page does not have yet, to add right there (also in the page settings).
     */
    _views(page, site, view) {
        const { viewing } = this.state;
        const missing = missingViews(page, site);
        return html`
            <div class="cayu-editor__views" role="group" aria-label="${get('editor.viewSwitch')}">
                ${pageViews(page, site).map(languageView => {
                    const missing = page.views[languageView]?.missing.length ?? 0;
                    const hint = missing === 1 ? 'editor.missingHintOne' : 'editor.missingHint';
                    return html`
                        <button type="button" class="pf-chip ${languageView === view ? 'pf-chip--selected' : ''}" aria-pressed="${languageView === view}"
                            title="${missing ? get(hint, { count: missing }) : nothing}"
                            @click="${() => languageView !== view && switchView(languageView)}">
                            ${viewLabel(languageView)}
                            ${missing ? html`<span class="cayu-editor__missing">${missing}<span class="pf-visually-hidden"> ${get('editor.missingTexts')}</span></span>` : ''}
                        </button>`;
                })}
            </div>
            ${missing.length ? html`
                <div class="cayu-editor__views" role="group" aria-label="${get('editor.addViews')}">
                    ${missing.map(languageView => html`
                        <button type="button" class="pf-chip cayu-editor__add-view" ?disabled="${viewing}"
                            aria-label="${get('editor.addView', { view: viewLabel(languageView) })}" title="${get('editor.addView', { view: viewLabel(languageView) })}"
                            @click="${() => addView(languageView)}">${icon('plus', 16)} ${viewLabel(languageView)}</button>`)}
                </div>` : ''}`;
    }

    _bar(page, site) {
        const { view, panel, status, viewing, ai } = this.state;
        return html`
            <header class="cayu-editor__bar">
                <a class="pf-icon-btn" href="/admin/pages" aria-label="${get('editor.back')}" title="${get('editor.back')}">${icon('arrow-left')}</a>
                <h1 class="cayu-editor__title">${pageTitle(page, site.defaultLanguage)}</h1>
                ${this._views(page, site, view)}
                <span class="cayu-editor__status cayu-editor__status--${status}" role="status">${get(`editor.status.${status}`)}</span>
                <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${viewing}" @click="${() => insertBlock(page.content.blocks.length)}">
                    ${icon('plus')} ${get('editor.addComponent')}
                </button>
                <button type="button" class="pf-btn pf-btn--text" aria-pressed="${panel === 'page'}"
                    @click="${() => (panel === 'page' ? closePanel() : openPanel('page'))}">
                    ${icon('settings')} ${get('editor.pageSettings')}
                </button>
                <button type="button" class="pf-btn pf-btn--text" aria-pressed="${panel === 'versions'}" @click="${() => toggleVersions()}">
                    ${icon('arrow-back-up')} ${get('editor.versions.button')}
                </button>
                ${ai.enabled ? html`
                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${viewing}"
                        @click="${() => checkWithAi()}">${icon('accessible')} ${get('accessibility.ai.check')}</button>` : ''}
                ${page.status === PAGE_STATUS.PUBLISHED && mayChangeLive(this.state.review) ? html`
                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${viewing}"
                        @click="${() => unpublish()}">${icon('arrow-back-up')} ${get('editor.unpublish')}</button>` : ''}
                ${publishState(page) === 'changed' ? html`
                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${viewing}"
                        @click="${() => discard()}">${icon('x')} ${get('editor.discard')}</button>` : ''}
                ${mayReject(this.state.review) ? html`
                    <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${viewing}"
                        @click="${() => store.dispatch(rejectOpened())}">${get('review.reject')}</button>` : ''}
                ${this.state.footer?.changed ? html`
                    <button type="button" class="pf-btn pf-btn--text cayu-editor__footer-publish" ?disabled="${viewing}"
                        title="${get('editor.footer.changed')}" aria-label="${get('editor.footer.publishChanged')}"
                        @click="${() => publishFooter()}">${get('editor.footer.publish')}<span class="cayu-editor__dot" aria-hidden="true"></span></button>` : ''}
                ${this._publishButton(page, viewing)}
            </header>`;
    }

    _viewing(viewing) {
        return html`
            <div class="pf-banner pf-banner--info pf-banner--action">
                <span class="pf-banner__text cayu-editor__revision-text" tabindex="-1">
                    ${get('editor.versions.viewing', { date: formatDateTime(viewing.dateModified) })}
                </span>
                <button type="button" class="pf-btn pf-btn--text" @click="${() => backToCurrent()}">${get('editor.versions.backToCurrent')}</button>
                <button type="button" class="pf-btn pf-btn--filled" @click="${() => restore()}">
                    ${icon('arrow-back-up')} ${get('editor.versions.restore')}
                </button>
            </div>`;
    }

    view() {
        const { loading, page, site, view, panel, message, error, viewing, eventDialog, noteDialog } = this.state;
        if (loading) {
            return spinner();
        }
        if (!page) {
            return html`<div class="pf-page">${errorBanner(infoText(error))}</div>`;
        }
        const title = pageTitle(page, site.defaultLanguage);
        return html`
            <div class="cayu-editor">
                ${this._bar(page, site)}
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                <cayu-page-review></cayu-page-review>
                ${viewing ? this._viewing(viewing) : ''}
                <div class="cayu-editor__body">
                    <iframe class="cayu-editor__frame" title="${get('editor.previewTitle', { title, view: viewLabel(view) })}"></iframe>
                    ${panel ? html`
                        <aside class="cayu-editor__panel" aria-label="${get('editor.panel')}">
                            <button type="button" class="pf-icon-btn cayu-editor__panel-close" aria-label="${get('editor.closePanel')}"
                                @click="${() => closePanel()}">${icon('x')}</button>
                            ${PANELS[panel]}
                        </aside>` : ''}
                </div>
            </div>
            ${eventDialog ? html`<cayu-event-dialog></cayu-event-dialog>` : ''}
            ${noteDialog ? html`<cayu-pinboard-note-dialog></cayu-pinboard-note-dialog>` : ''}
        `;
    }
}

customElements.define('cayu-editor-page', EditorPage);
