import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { icon } from '../../../shared/icons.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { openSocial, saveSocial } from '../control/SocialRequests.js';
import { socialAddressTyped, socialPlatformChosen, socialRowAdded, socialRowRemoved } from '../entity/SocialSlice.js';
import { SOCIAL_PLATFORMS, platformName } from '../entity/social.js';

/** As long as an address may be (SocialLinks.MAX_URL in core). */
const MAX_URL = 500;

/**
 * The card of the social media links in the settings (ticket #28): per link the address of the profile and its platform (chosen from the address
 * beforehand); the footer of the website shows them as icons. Only links — nothing of the platforms is loaded.
 */
class SocialSettings extends BaseElement {
    extractState(state) {
        return state.social;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openSocial());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveSocial());
    }

    _row(row, index) {
        const number = index + 1;
        return html`
            <div class="cayu-social-row">
                <cayu-input control-id="cayu-social-url-${index}" type="url" maxlength="${MAX_URL}" placeholder="https://"
                    .label="${get('settings.social.address', { number })}" .value="${row.url}"
                    @field-change="${(event) => store.dispatch(socialAddressTyped({ index, url: event.detail.value }))}"></cayu-input>
                <cayu-select control-id="cayu-social-platform-${index}" .label="${get('settings.social.platform', { number })}" .value="${row.platform}"
                    .options="${SOCIAL_PLATFORMS.map(key => ({ value: key, label: platformName(key, get) }))}"
                    @field-change="${(event) => store.dispatch(socialPlatformChosen({ index, platform: event.detail.value }))}"></cayu-select>
                <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => store.dispatch(socialRowRemoved(index))}"
                    aria-label="${get('settings.social.remove', { number })}">${icon('trash')}</button>
            </div>`;
    }

    view() {
        const { loading, rows, saving, message, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-social">
                <h2 class="pf-section__title" id="cayu-settings-social">${get('settings.social.title')}</h2>
                <p class="pf-hint">${get('settings.social.hint')}</p>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading ? '' : html`
                    <form @submit="${(event) => this._save(event)}">
                        ${rows.map((row, index) => this._row(row, index))}
                        <div class="pf-section__actions">
                            <button type="button" class="pf-btn pf-btn--text" @click="${() => store.dispatch(socialRowAdded())}">
                                ${icon('plus', 18)} ${get('settings.social.add')}</button>
                            <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${saving}">${get('settings.social.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }
}

customElements.define('cayu-social-settings', SocialSettings);
