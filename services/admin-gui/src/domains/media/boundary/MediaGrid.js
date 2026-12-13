import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { fileIcon, hasPicture, isImage, mediaUrl } from '../entity/MediaFiles.js';

/** Width of the preview asked for: a card is at least 180 px wide (style.css) and grows with the page — 480 stays sharp on screens with dense pixels. */
const CARD_PREVIEW_WIDTH = 480;
/** Size of the icon of a file without a picture (px). */
const FILE_ICON_SIZE = 40;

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
                                ${hasPicture(media)
                                    ? html`<img src="${mediaUrl(media, CARD_PREVIEW_WIDTH)}" alt="" loading="lazy">`
                                    : icon(fileIcon(media), FILE_ICON_SIZE)}
                            </span>
                            <span class="cayu-media-card__name">${media.fileName}</span>
                            ${missingAlt ? html`<span class="pf-badge pf-badge--warning">${get('media.altMissing')}</span>` : ''}
                        </button>
                    </li>`;
            })}
        </ul>`;
}
