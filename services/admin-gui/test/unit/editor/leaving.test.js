// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));

// the draft and the server: whether something is unsaved, and whether saving works
const draft = vi.hoisted(() => ({ unsaved: false, works: true }));
vi.mock('../../../src/domains/editor/control/EditorSaving.js', () => ({
    edited: () => {},
    hasUnsaved: () => draft.unsaved,
    saveNow: async () => {
        draft.unsaved = draft.unsaved && !draft.works;
        return draft.works;
    },
}));

import '../../../src/domains/editor/boundary/EditorPage.js';

const PREVENTED = 'prevented';
const commands = { prevent: () => PREVENTED };
const leave = () => document.createElement('cayu-editor-page').onBeforeLeave({}, commands);

describe('leaving the editor', () => {
    beforeEach(() => {
        document.body.replaceChildren();
        Object.assign(draft, { unsaved: true, works: true });
    });

    it('savesFirstAndDoesNotAsk', async () => {
        expect(await leave()).toBeUndefined();
        expect(draft.unsaved).toBe(false);
    });

    it.each([['common.cancel', PREVENTED], ['common.leave', undefined]])('asksWhenSavingFailed: %s', async (button, answer) => {
        draft.works = false;
        const left = leave();
        await userEvent.click(await screen.findByRole('button', { name: button }));
        expect(await left).toBe(answer);
    });
});
