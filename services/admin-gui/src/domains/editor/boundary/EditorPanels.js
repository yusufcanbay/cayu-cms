import { html } from '../../../libs/lit-html.js';
import { componentName } from '../entity/ComponentName.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { MENU, PAGE_STATUS } from '../../../shared/contracts.js';
import { saveAndRefresh, frameEditor } from './EditorHost.js';
import { edited } from '../control/EditorSaving.js';
import { blockOf } from '../entity/EditorDraft.js';
import { translationChanged } from '../entity/EditorSlice.js';
import { blockPanel } from './BlockPanel.js';
import { blockContext, viewLabel } from './EditorItems.js';
import { addSubEntry, changeMenu, menuTitle, newSubPage, wholeMenu } from './EditorMenu.js';
import { menuEntryPanel } from './MenuEntryPanel.js';
import { pagePanel } from './PagePanel.js';
import { addView, removeView, saveTemplate, unpublishFromMenu, viewRevision } from './EditorPublishing.js';
import { mayTakeOffline } from '../../review/entity/ReviewSlice.js';
import { versionsPanel } from './VersionsPanel.js';

/*
 * The panels beside the page in the editor — each reads the editor in the store (EditorSlice.js) itself:
 * <cayu-editor-block-panel> the settings of the chosen block, <cayu-editor-page-panel> those of the page,
 * <cayu-editor-menu-panel> its entry in a menu, <cayu-editor-versions-panel> its earlier versions.
 */

/** The part of the store the panels read. */
const editorState = (state) => ({ ...state.editor, site: state.site.site, pages: state.pages.list, eventCategories: state.events.categories });

class EditorBlockPanel extends BaseElement {
    extractState(state) {
        return editorState(state);
    }

    view() {
        const { page, footer, schemas, selectedId } = this.state;
        const block = page ? blockOf(page, selectedId, footer) : null;
        if (!block || !schemas[block.type]) {
            return '';
        }
        return html`
            <h2 class="cayu-panel__title" tabindex="-1">${componentName(schemas[block.type], get, document.documentElement.lang)}</h2>
            ${blockPanel(blockContext(block.id, () => this.triggerViewUpdate()))}`;
    }
}

class EditorPagePanel extends BaseElement {
    extractState(state) {
        return editorState(state);
    }

    view() {
        const { page, site, view } = this.state;
        if (!page) {
            return '';
        }
        return html`
            <h2 class="cayu-panel__title" tabindex="-1">${get('editor.pageSettings')}</h2>
            ${pagePanel({
                page, site, view, viewLabel,
                onTranslation: (key, value) => {
                    edited(translationChanged({ key, value }));
                    saveAndRefresh();
                },
                onAddView: addView,
                onRemoveView: removeView,
                onSaveTemplate: saveTemplate,
            })}`;
    }
}

class EditorMenuPanel extends BaseElement {
    extractState(state) {
        return { ...editorState(state), review: state.review.page };
    }

    view() {
        const { menuEdit, page, pages, site, icons, review } = this.state;
        // this page's entry just removed: the panel closes once the menu is saved
        if (!menuEdit || menuEdit.entryIndex < 0) {
            return '';
        }
        const { items } = menuEdit;
        const entry = items[menuEdit.entryIndex];
        return html`
            <h2 class="cayu-panel__title" tabindex="-1">${menuTitle(entry)}</h2>
            ${menuEntryPanel({
                menu: menuEdit.menu, items, entry, pages, site, icons, viewLabel,
                // the main menu at the side stands one below the other (its entries and their sub entries); else side by side
                vertical: menuEdit.menu === MENU.MAIN && frameEditor()?.isMenuAtTheSide() === true,
                // with the four-eyes principle only people who may review take a page off the website (like in the editor)
                pageOnline: page.status === PAGE_STATUS.PUBLISHED && mayTakeOffline(review),
                onUnpublish: (pageId) => unpublishFromMenu(menuEdit.menu, pageId),
                onMenu: changeMenu,
                onAddSub: addSubEntry,
                onNewSubPage: newSubPage,
                onWholeMenu: wholeMenu,
            })}`;
    }
}

class EditorVersionsPanel extends BaseElement {
    extractState(state) {
        return editorState(state);
    }

    view() {
        const { revisions, viewing } = this.state;
        return html`
            <h2 class="cayu-panel__title" tabindex="-1">${get('editor.versions.button')}</h2>
            ${versionsPanel({ revisions, viewingId: viewing?.id, onView: viewRevision })}`;
    }
}

customElements.define('cayu-editor-block-panel', EditorBlockPanel);
customElements.define('cayu-editor-page-panel', EditorPagePanel);
customElements.define('cayu-editor-menu-panel', EditorMenuPanel);
customElements.define('cayu-editor-versions-panel', EditorVersionsPanel);
