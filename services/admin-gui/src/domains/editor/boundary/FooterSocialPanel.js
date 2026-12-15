import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { icon } from '../../../shared/icons.js';
import { footerSocialAdded, footerSocialAddressTyped, footerSocialMoved, footerSocialPlatformChosen, footerSocialRemoved } from '../entity/EditorSlice.js';
import { AUTOSAVE_DELAY } from '../control/EditorSaving.js';
import { socialRowView } from '../../settings/boundary/SocialRow.js';
import { saveAndRefresh } from './EditorHost.js';

/** The component whose side panel edits the website's social media links (ticket #45). */
export const FOOTER_SOCIAL = 'footer-social';

/** As many profiles as the website takes (SocialLinks.MAX_LINKS in core). */
const MAX_PROFILES = 20;

/**
 * <cayu-footer-social>: the social media links of the website in the side panel of the footer's social media block (ticket #45). They belong to the
 * footer's draft like its blocks — saved on their own a moment after the last change, online when the footer is published; the block only says where
 * the icons stand. Per profile its address and platform (told by the address), moved, removed, one more added.
 */
class FooterSocialPanel extends BaseElement {
    extractState(state) {
        return { rows: state.editor.footer?.social ?? [] };
    }

    disconnectedCallback() {
        super.disconnectedCallback();
        // closed while typing: what was typed is still saved
        if (this._timer) {
            clearTimeout(this._timer);
            saveAndRefresh();
        }
    }

    /** A change saved and shown in the preview — typing on waits a moment, so not every letter is sent. */
    _changed(action, later = false) {
        store.dispatch(action);
        clearTimeout(this._timer);
        if (later) {
            this._timer = setTimeout(() => {
                this._timer = null;
                saveAndRefresh();
            }, AUTOSAVE_DELAY);
            return;
        }
        this._timer = null;
        saveAndRefresh();
    }

    _row(row, index, count) {
        return socialRowView(row, index, count, 'cayu-footer-social', {
            url: (url) => this._changed(footerSocialAddressTyped({ index, url, footer: true }), true),
            platform: (platform) => this._changed(footerSocialPlatformChosen({ index, platform, footer: true })),
            remove: () => this._changed(footerSocialRemoved({ index, footer: true })),
            up: () => this._changed(footerSocialMoved({ index, to: index - 1, footer: true })),
            down: () => this._changed(footerSocialMoved({ index, to: index + 1, footer: true })),
        });
    }

    view() {
        const { rows } = this.state;
        return html`
            <p class="pf-hint">${get('editor.footer.socialHint')}</p>
            <div class="cayu-panel__list">
                ${rows.map((row, index) => this._row(row, index, rows.length))}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${rows.length >= MAX_PROFILES}"
                        @click="${() => store.dispatch(footerSocialAdded({ footer: true }))}">${icon('plus', 18)} ${get('settings.social.add')}</button>
                </div>
            </div>`;
    }
}

customElements.define('cayu-footer-social', FooterSocialPanel);
