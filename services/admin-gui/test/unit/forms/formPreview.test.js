// @vitest-environment happy-dom
import { afterEach, expect, it, vi } from 'vitest';

vi.mock('../../../src/App.js', () => ({ get: (key) => key, listenForLangChanged: () => () => {} }));

import '../../../src/domains/forms/boundary/FormPreview.js';

afterEach(() => vi.restoreAllMocks());

it('aNoteIsReadWithoutPuttingItsHtmlIntoThePage', () => {
    // HTML in an element of the page would already load its pictures and run what hangs on them, even before it is shown
    const made = vi.spyOn(document, 'createElement');
    const text = customElements.get('cayu-form-preview').prototype._plain('<p>Bitte <b>nüchtern</b> kommen</p><ul><li>Karte</li><li>Befund</li></ul><img src="x" onerror="alert(1)">');
    expect(text).toBe('Bitte nüchtern kommen\n• Karte\n• Befund');
    expect(made).not.toHaveBeenCalled();
});
