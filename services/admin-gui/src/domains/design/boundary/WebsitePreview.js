import { html, nothing } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { loadWebsitePreview } from '../../pages/control/PageControl.js';

/**
 * The preview of the website beside the design and the own CSS: a page in a view, loaded into the frame. Only the page asked for last is shown —
 * an older one may be loaded after it. loaded(doc): a page is in the frame; failed(errorInfo): the page asked for last could not be loaded.
 */
export class WebsitePreview {
    constructor({ loaded, failed }) {
        this._loaded = loaded;
        this._failed = failed;
        this._key = null;
        this._frame = null;
    }

    /**
     * Called after each drawing of the page, loads only when something changed: the page, its view, what it is drawn with (version) or the
     * frame — the router may use the element again, its frame drawn anew while loading.
     */
    async show(frame, { pageId, view }, version) {
        const key = JSON.stringify([pageId, view, version]);
        if (!frame || !pageId || (key === this._key && frame === this._frame)) {
            return;
        }
        this._key = key;
        this._frame = frame;
        if (!frame.dataset.wired) {
            frame.dataset.wired = 'true';
            frame.addEventListener('load', () => this._loaded(frame.contentDocument));
        }
        const isNewest = () => key === this._key && frame === this._frame;
        try {
            const page = await loadWebsitePreview(pageId, view);
            if (isNewest()) {
                frame.srcdoc = page;
            }
        } catch (err) {
            if (isNewest()) {
                this._failed(errorInfo(err, 'design.previewFailed'));
            }
        }
    }

    /** The next drawing loads the same page once more (after a failure). */
    forget() {
        this._key = null;
    }
}

/** The preview as the page shows it: the frame, why it could not be loaded with a button to try again, or that there is no page yet. */
export function previewSection({ pageId }, error, retry) {
    const reason = infoText(error);
    return html`
        <section class="cayu-design__preview" aria-label="${get('design.preview')}">
            ${reason ? html`
                <div class="cayu-design__preview-error">
                    ${errorBanner(reason)}
                    <button type="button" class="pf-btn pf-btn--outlined" @click="${retry}">${get('design.previewRetry')}</button>
                </div>` : nothing}
            ${pageId
                ? html`<iframe class="cayu-design__frame" title="${get('design.previewTitle')}"></iframe>`
                : html`<div class="pf-empty">${get('design.noPreview')}</div>`}
        </section>`;
}
