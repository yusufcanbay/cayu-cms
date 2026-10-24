import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { fileIcon, isImage, mediaUrl } from '../control/MediaControl.js';

/**
 * Grid of media cards. `onPick(media)` is called on click; the card says whether the alt text is missing.
 */
export function mediaGrid(items, { language, onPick, selectedId = null }) {
    return html`
        <ul class="cayu-media-grid" role="list">
            ${items.map(media => {
                const alt = media.altTexts?.[language] ?? '';
                const missingAlt = isImage(media) && !alt;
                return html`
                    <li>
                        <button type="button" class="cayu-media-card ${media.id === selectedId ? 'cayu-media-card--selected' : ''}"
                            aria-pressed="${selectedId ? media.id === selectedId : 'false'}"
                            @click="${() => onPick(media)}">
                            <span class="cayu-media-card__preview">
                                ${isImage(media)
                                    ? html`<img src="${mediaUrl(media, 480)}" alt="" loading="lazy">`
                                    : icon(fileIcon(media), 40)}
                            </span>
                            <span class="cayu-media-card__name">${media.fileName}</span>
                            ${missingAlt ? html`<span class="pf-badge pf-badge--warning">${get('media.altMissing')}</span>` : ''}
                        </button>
                    </li>`;
            })}
        </ul>`;
}
