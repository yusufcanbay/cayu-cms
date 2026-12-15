import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import { SOCIAL_PLATFORMS, platformName } from '../entity/social.js';

/** As long as an address may be (SocialLinks.MAX_URL in core). */
const MAX_URL = 500;

/**
 * One profile of the social media links (ticket #28): its address and its platform (told by the address beforehand), a button to remove it and — where
 * the order can change (the footer, ticket #45) — to move it. Shared by the settings and the side panel of the footer's social media block.
 * on: { url(url), platform(platform), remove(), up(), down() } — without up/down no buttons to move.
 */
export function socialRowView(row, index, count, idPrefix, on) {
    const number = index + 1;
    return html`
        <div class="cayu-social-row${on.up ? ' cayu-social-row--movable' : ''}">
            <cayu-input control-id="${idPrefix}-url-${index}" type="url" maxlength="${MAX_URL}" placeholder="https://"
                .label="${get('settings.social.address', { number })}" .value="${row.url ?? ''}"
                @field-change="${(event) => on.url(event.detail.value)}"></cayu-input>
            <cayu-select control-id="${idPrefix}-platform-${index}" .label="${get('settings.social.platform', { number })}" .value="${row.platform}"
                .options="${SOCIAL_PLATFORMS.map(key => ({ value: key, label: platformName(key, get) }))}"
                @field-change="${(event) => on.platform(event.detail.value)}"></cayu-select>
            ${on.up ? html`
                <button type="button" class="pf-icon-btn" ?disabled="${index === 0}" aria-label="${get('editor.entryUp', { number })}"
                    @click="${() => on.up()}">${icon('arrow-up')}</button>
                <button type="button" class="pf-icon-btn" ?disabled="${index === count - 1}" aria-label="${get('editor.entryDown', { number })}"
                    @click="${() => on.down()}">${icon('arrow-down')}</button>` : ''}
            <button type="button" class="pf-icon-btn pf-icon-btn--danger" @click="${() => on.remove()}"
                aria-label="${get('settings.social.remove', { number })}">${icon('trash')}</button>
        </div>`;
}
