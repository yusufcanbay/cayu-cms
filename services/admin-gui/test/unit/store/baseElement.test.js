// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { html } from '../../../src/libs/lit-html.js';
import BaseElement from '../../../src/BaseElement.js';
import store from '../../../src/store/Store.js';
import { viewChanged } from '../../../src/domains/audit/entity/AuditSlice.js';

/** A card that changes the store as soon as it is put into the page (like the cards of the settings, which start loading). */
class LoadingCard extends BaseElement {
    extractState(state) {
        return state.audit;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(viewChanged({ q: 'card' }));
    }

    view() {
        return html`<p>${this.state.q}</p>`;
    }
}
customElements.define('test-loading-card', LoadingCard);

class OuterPage extends BaseElement {
    extractState(state) {
        return state.audit;
    }

    view() {
        this.drawn = (this.drawn ?? 0) + 1;
        return html`<div class="outer"><test-loading-card></test-loading-card></div>`;
    }
}
customElements.define('test-outer-page', OuterPage);

describe('BaseElement', () => {
    it('drawsOnceAfterTheStoreChangedEvenWhenAnInnerElementChangesItWhileDrawn', async () => {
        const page = document.createElement('test-outer-page');
        document.body.appendChild(page);
        await Promise.resolve();
        await Promise.resolve();
        expect(page.querySelectorAll('.outer')).toHaveLength(1);
        expect(page.drawn).toBe(2);
        expect(page.querySelector('p').textContent).toBe('card');
        page.remove();
    });
});
