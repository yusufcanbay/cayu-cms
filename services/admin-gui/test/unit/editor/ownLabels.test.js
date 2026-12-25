// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/App.js', () => ({ get: (key) => `[${key}]`, listenForLangChanged: () => () => {} }));

import { html, render } from '../../../src/libs/lit-html.js';
import { control } from '../../../src/domains/editor/boundary/BlockControls.js';

/** The label an extension (e.g. a shop) gives its own field: CaYu has no text for it. */
const OWN_LABEL = 'Ziel des Angebots';

afterEach(() => render('', document.body));

describe('a field with its own label', () => {
    it.each([
        ['a link', { kind: 'url' }],
        ['a slider', { kind: 'number', min: 1, max: 10, step: 1 }],
        ['chosen posts', { kind: 'posts' }],
    ])('showsItAt %s', (_name, field) => {
        const own = { ...field, label: { de: OWN_LABEL, en: OWN_LABEL } };
        // posts are listed only where they are chosen by hand
        const block = { id: 'b1', type: 'offer', data: { selection: 'chosen' } };
        const schema = { fields: { offer: own, selection: { kind: 'choice', choices: ['latest', 'chosen'] } } };
        const ctx = { block, schema, view: 'de', language: 'de', posts: [], pages: [], pathOf: () => null, onValue: () => {} };
        render(html`${control(ctx, 'offer', 'offer', own)}`, document.body);
        expect(document.body.textContent).toContain(OWN_LABEL);
        expect(document.body.textContent).not.toContain('[fields.offer]');
    });
});
