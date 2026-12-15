import { footerPublished } from '../control/FooterRequests.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { promptDialog } from '../../../shared/components/PromptDialog.js';
import { pageTitle, pageViews } from '../../../shared/utils/views.js';
import { formatDateTime } from '../../../shared/utils/dates.js';
import { loadPageHints } from '../../accessibility/control/AccessibilityControl.js';
import { publishCheckDialog } from '../../accessibility/boundary/PublishCheckDialog.js';
import { aiCheckDialog } from '../../accessibility/boundary/AiCheckDialog.js';
import { discardChanges, loadVersions, publishDraft, restoreVersion, saveAsTemplate, unpublishOne } from '../control/EditorPageRequests.js';
import { saveNow } from '../control/EditorSaving.js';
import { loadPageReview, submitPage } from '../../review/control/ReviewRequests.js';
import { formsWithoutConsent, revisionView } from '../entity/EditorDraft.js';
import { editorSaid, panelClosed, panelOpened, revisionShown, viewAdded, viewChosen, viewRemoved } from '../entity/EditorSlice.js';
import { viewLabel } from './EditorItems.js';
import { openMenuEntry, pageSaid } from './EditorMenu.js';
import { frameEditor, inEditor, refreshPreview, saveAndRefresh } from './EditorHost.js';

/*
 * The page as a whole: its views (switch, add, remove), putting it online or taking it off, the AI check, and its
 * earlier versions (look at one, restore it).
 */

const editor = () => store.getState().editor;
const site = () => store.getState().site.site;

/** The draft saved first; false when that failed (the error shows — nothing else happens then). */
async function savedFirst() {
    await saveNow();
    return editor().status !== 'error';
}

export async function switchView(view) {
    await saveNow();
    store.dispatch(viewChosen(view));
    await refreshPreview();
}

export async function addView(view) {
    store.dispatch(viewAdded({ view, defaultLanguage: site().defaultLanguage }));
    await saveAndRefresh();
    await switchView(view);
}

export async function removeView(view) {
    if (await confirmDialog({ title: get('editor.removeViewTitle', { view: viewLabel(view) }), text: get('editor.removeViewText'),
        confirmLabel: get('editor.removeView'), danger: true })) {
        store.dispatch(viewRemoved({ view, site: site() }));
        await saveAndRefresh();
    }
}

/** A block in a view, selected with its settings beside it — from a hint of the dialog or the overview. */
export async function showBlock(view, blockId) {
    if (view !== editor().view) {
        await switchView(view);
    }
    if (editor().page.content.blocks.some(block => block.id === blockId)) {
        store.dispatch(panelOpened({ panel: 'block', selectedId: blockId }));
        frameEditor()?.scrollTo(blockId);
    }
}

/** The hints of every view of the page that goes online; none if the check is not reachable — it never blocks. */
async function hintsBeforePublishing() {
    const { page } = editor();
    const views = pageViews(page, site()).filter(view => page.translations[view]);
    try {
        const found = await Promise.all(views.map(view => loadPageHints(page.id, view)));
        return views.map((view, index) => ({ view, hints: found[index] })).filter(group => group.hints.length > 0);
    } catch {
        return [];
    }
}

/**
 * Before publishing: the accessibility hints — only hints: publishing anyway stays possible; the AI check is offered,
 * never forced. True when the page goes online now.
 */
async function checkedBeforePublishing() {
    const groups = await hintsBeforePublishing();
    const { ai, page } = editor();
    if (groups.length === 0 && !ai.enabled) {
        return true;
    }
    const choice = await publishCheckDialog(groups, ai);
    if (choice === null) {
        return false;
    }
    if (choice === 'ai') {
        const views = pageViews(page, site()).filter(view => page.translations[view]);
        const result = await aiCheckDialog({ pageId: page.id, views, status: ai, publishing: true });
        if (result === 'publish') {
            return true;
        }
        if (result?.blockId) {
            await showBlock(result.view, result.blockId);
        }
        return false;
    }
    if (choice === 'publish') {
        return true;
    }
    await showBlock(choice.view, choice.hint.blockId);
    return false;
}

/** A form on the page without the consent to data protection: said once more, publishing anyway stays possible. */
async function consentChecked() {
    const { page, forms } = editor();
    const without = formsWithoutConsent(page, forms);
    if (!without.length) {
        return true;
    }
    return confirmDialog({ title: get('editor.consentMissingTitle'),
        text: get('editor.consentMissingText', { forms: without.map(form => form.name).join(', ') }),
        confirmLabel: get('editor.consentPublishAnyway') });
}

export async function publish() {
    if (!await savedFirst() || !await consentChecked() || !await checkedBeforePublishing()) {
        return;
    }
    // an admin's footer goes online with the page (ticket #45), first and without building: the page's publishing builds the website once —
    // refused (legal notice or privacy policy missing) it stays a draft and its error is shown, the page goes online all the same
    const footerFirst = editor().footer?.changed ? await store.dispatch(footerPublished({ build: false })) : null;
    const published = await store.dispatch(publishDraft(editor().page.id));
    // published or refused: the review state may have changed either way (ticket #8)
    store.dispatch(loadPageReview(editor().page.id));
    if (published.error) {
        if (footerFirst && !footerFirst.error) {
            // the footer is online without the page: the website is built for it alone
            store.dispatch(footerPublished());
        }
        return;
    }
    if (footerFirst?.error) {
        return;
    }
    const views = published.payload.views;
    // languages switched off for the site are not mentioned — they never go online
    const shown = pageViews(editor().page, site()).filter(view => views[view]);
    const online = shown.filter(view => views[view].published).map(viewLabel).join(', ');
    const offline = shown.filter(view => !views[view].published)
        .map(view => `${viewLabel(view)} (${get('views.missing', { count: views[view].missing.length })})`).join(', ');
    if (offline) {
        store.dispatch(editorSaid({ key: 'editor.publishedPartly', values: { online, offline } }));
    } else {
        store.dispatch(editorSaid({ key: 'editor.published', values: { online } }));
    }
}

/** Only the footer of every page online (ticket #45) — when the page itself has nothing new to publish. */
export async function publishFooter() {
    if (!await savedFirst()) {
        return;
    }
    const published = await store.dispatch(footerPublished());
    if (!published.error) {
        store.dispatch(editorSaid({ key: 'editor.footer.published' }));
    }
}

/** Four-eyes principle (ticket #8): the draft saved, then handed in for review instead of published. */
export async function handIn() {
    if (!await savedFirst()) {
        return;
    }
    const submitted = await store.dispatch(submitPage(editor().page.id));
    if (!submitted.error) {
        store.dispatch(editorSaid({ key: 'review.submitted' }));
    }
}

/** Drops the changes since publishing (asked first): the draft is again what the website shows; the versions keep what was dropped. */
export async function discard() {
    if (!await confirmDialog({ title: get('editor.discardTitle'), text: get('editor.discardText'), confirmLabel: get('editor.discard'),
        danger: true })) {
        return;
    }
    await saveNow();
    const { page, view } = editor();
    const discarded = await store.dispatch(discardChanges(page.id));
    if (discarded.error) {
        return;
    }
    // a view added since publishing is gone with the changes
    if (!discarded.payload.translations[view]) {
        store.dispatch(viewChosen(site().defaultLanguage));
    }
    store.dispatch(editorSaid({ key: 'editor.discarded' }));
    await refreshPreview();
}

/** Takes the page off the website for a while — it stays as a draft, publishing brings it back. */
export async function unpublish() {
    if (!await savedFirst()) {
        return;
    }
    const unpublished = await store.dispatch(unpublishOne(editor().page.id));
    if (!unpublished.error) {
        store.dispatch(pageSaid('editor.unpublished', unpublished.payload));
        await refreshPreview();
    }
}

/**
 * "Von der Website nehmen" in the menu panel: this page (as in the toolbar), or one of the pages below its entry —
 * it stays a draft and in the menu; the panel and the preview show it at once.
 */
export async function unpublishFromMenu(menu, pageId) {
    if (pageId === editor().page.id) {
        await unpublish();
        return;
    }
    const unpublished = await store.dispatch(unpublishOne(pageId));
    if (!unpublished.error) {
        store.dispatch(pageSaid('editor.unpublished', unpublished.payload));
        await openMenuEntry(menu, true);
        await refreshPreview();
    }
}

/** The AI's view of this view of the page — saved first, so it sees what is on the screen. */
export async function checkWithAi() {
    if (!await savedFirst()) {
        return;
    }
    const { page, view, ai } = editor();
    const result = await aiCheckDialog({ pageId: page.id, views: [view], status: ai });
    if (result?.blockId) {
        await showBlock(result.view, result.blockId);
    }
}

// ── Versions ──────────────────────────────────────────────────────────────

export function toggleVersions() {
    if (editor().panel === 'versions') {
        closePanel();
        return;
    }
    store.dispatch(panelOpened({ panel: 'versions' }));
    store.dispatch(loadVersions(editor().page.id));
}

export async function viewRevision(revision) {
    await saveNow();
    store.dispatch(revisionShown(revision));
    await refreshPreview();
    inEditor('.cayu-editor__revision-text')?.focus();
}

export async function backToCurrent() {
    store.dispatch(revisionShown(null));
    await refreshPreview();
}

export async function restore() {
    const { viewing, page, view } = editor();
    const date = formatDateTime(viewing.dateModified);
    if (!await confirmDialog({ title: get('editor.versions.restoreTitle'), text: get('editor.versions.restoreText', { date }),
        confirmLabel: get('editor.versions.restoreConfirm') })) {
        return;
    }
    await saveNow();
    const restored = await store.dispatch(restoreVersion({ pageId: page.id, revisionId: viewing.id }));
    if (restored.error) {
        return;
    }
    if (!restored.payload.translations[view]) {
        store.dispatch(viewChosen(revisionView(viewing, view, site().defaultLanguage)));
    }
    store.dispatch(editorSaid({ key: 'editor.versions.restored', values: { date } }));
    await store.dispatch(loadVersions(page.id));
    await refreshPreview();
}

/** Leaves an earlier version (if one is shown) and closes the panel. */
export async function closePanel() {
    const wasViewing = editor().viewing;
    store.dispatch(panelClosed());
    if (wasViewing) {
        await refreshPreview();
    }
}

/** Another panel beside the page — leaving an earlier version that was shown. */
export async function openPanel(panel) {
    const wasViewing = editor().viewing;
    store.dispatch(panelOpened({ panel }));
    if (wasViewing) {
        await refreshPreview();
    }
}

/** "Save as template": the current draft (saved first) becomes an own template for new pages. */
export async function saveTemplate() {
    const { page } = editor();
    const name = await promptDialog({ title: get('editor.saveAsTemplate'), label: get('editor.templateName'),
        value: pageTitle(page, site().defaultLanguage), confirmLabel: get('common.save') });
    if (!name?.trim()) {
        return;
    }
    await saveNow();
    const saved = await store.dispatch(saveAsTemplate({ name: name.trim(), pageId: page.id }));
    if (!saved.error) {
        store.dispatch(editorSaid({ key: 'editor.templateSaved', values: { name: name.trim() } }));
    }
}
