// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));

import '../../../src/shared/components/SecretCopy.js';

const LINK = 'https://example.org/admin/invite#tok';

describe('cayu-secret-copy', () => {
    let copied;
    let user;

    beforeEach(() => {
        user = userEvent.setup();
        copied = vi.fn();
        const field = document.createElement('cayu-secret-copy');
        Object.assign(field, { label: 'Link', value: LINK, copyLabel: 'Kopieren' });
        field.addEventListener('copied', copied);
        document.body.appendChild(field);
    });

    afterEach(() => {
        document.body.replaceChildren();
        vi.unstubAllGlobals();
    });

    const copy = () => user.click(screen.getByRole('button', { name: 'Kopieren' }));
    /** The browser of this test with another clipboard. */
    const withClipboard = (clipboard) => vi.stubGlobal('navigator', { clipboard });

    it('saysCopiedOnlyOnceTheTextIsOnTheClipboard', async () => {
        const writeText = vi.fn(async () => {});
        withClipboard({ writeText });
        await copy();
        expect(writeText).toHaveBeenCalledWith(LINK);
        expect(copied).toHaveBeenCalledTimes(1);
        expect(screen.queryByRole('alert')).toBeNull();
    });

    it.each([['noClipboard', undefined], ['refusedByTheBrowser', { writeText: async () => { throw new Error('denied'); } }]])(
        'saysHowToCopyByHandWithTheTextSelected %s', async (_name, clipboard) => {
            withClipboard(clipboard);
            await copy();
            expect(copied).not.toHaveBeenCalled();
            expect((await screen.findByRole('alert')).textContent).toContain('common.copyByHand');
            const input = screen.getByRole('textbox', { name: 'Link' });
            expect(document.activeElement).toBe(input);
            expect([input.selectionStart, input.selectionEnd]).toEqual([0, LINK.length]);
            // the next try starts without the message
            withClipboard({ writeText: async () => {} });
            await copy();
            expect(screen.queryByRole('alert')).toBeNull();
        });
});
