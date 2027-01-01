import { html, nothing } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { loadWebsitePreview } from '../../pages/control/PageControl.js';

/**
 * The preview of the website beside the design and the own CSS: a page in a view, loaded into the frame. Only the page asked for last is shown —
 * an older one may be loaded after it. loaded(doc): a page is in the frame; failed(errorInfo): the page asked for last could not be loaded;
 * load(pageId, view): asks the server for the page (as saved, unless the page brings its own). The same page drawn again stays scrolled where it was.
 */
export class WebsitePreview {
    constructor({ loaded, failed, load = loadWebsitePreview }) {
        this._loaded = loaded;
        this._failed = failed;
        this._load = load;
        this._key = null;
        this._frame = null;
        this._drawn = { page: null, scrollTop: 0, loading: false };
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
            frame.addEventListener('load', () => this._onLoad(frame));
        }
        const isNewest = () => key === this._key && frame === this._frame;
        try {
            const page = await this._load(pageId, view);
            if (isNewest()) {
                this._draw(frame, JSON.stringify([pageId, view]), page);
            }
        } catch (err) {
            if (isNewest()) {
                this._failed(errorInfo(err, 'design.previewFailed'));
            }
        }
    }

    /** The place scrolled to is kept for the same page; while one is still loading, the place noted before it counts. */
    _draw(frame, page, content) {
        let scrollTop = 0;
        if (page === this._drawn.page) {
            scrollTop = this._drawn.loading ? this._drawn.scrollTop : frame.contentWindow?.scrollY ?? 0;
        }
        this._drawn = { page, scrollTop, loading: true };
        frame.srcdoc = content;
    }

    _onLoad(frame) {
        this._drawn.loading = false;
        frame.contentWindow?.scrollTo({ top: this._drawn.scrollTop, behavior: 'instant' });
        this._loaded(frame.contentDocument);
    }

    /** The next drawing loads the same page once more (after a failure). */
    forget() {
        this._key = null;
    }
}

/** The preview as the page shows it: the frame, why it could not be loaded with a button to try again, or that there is no page yet. note: a line above it, read out when it appears. */
export function previewSection({ pageId }, error, retry, note = '') {
    const reason = infoText(error);
    return html`
        <section class="cayu-design__preview" aria-label="${get('design.preview')}">
            <p class="cayu-design__preview-note" role="status">${note}</p>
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
