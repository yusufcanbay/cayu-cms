// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));
vi.mock('../../../src/shared/utils/richText.js', async (importOriginal) => ({ ...await importOriginal(), updateToolbar: vi.fn() }));

import { updateToolbar } from '../../../src/shared/utils/richText.js';
import '../../../src/shared/components/RichTextField.js';

// the old way browsers format text: not in the test's document
document.execCommand = () => true;

afterEach(() => document.body.replaceChildren());

describe('the toolbar of formatted text', () => {
    it('followsTheCursorAlsoAfterTheFieldWasMoved', () => {
        const field = document.body.appendChild(document.createElement('cayu-rich-text'));
        // moved to another place in the page: taken out and put in again
        document.body.appendChild(document.createElement('section')).appendChild(field);
        field.querySelector('[role="textbox"]').focus();
        updateToolbar.mockClear();
        document.dispatchEvent(new Event('selectionchange'));
        expect(updateToolbar).toHaveBeenCalledTimes(1);
    });

    it('isLeftAloneOnceTheFieldIsGone', () => {
        const field = document.body.appendChild(document.createElement('cayu-rich-text'));
        field.remove();
        updateToolbar.mockClear();
        document.dispatchEvent(new Event('selectionchange'));
        expect(updateToolbar).not.toHaveBeenCalled();
    });
});
