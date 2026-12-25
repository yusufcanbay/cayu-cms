// @vitest-environment happy-dom
import { afterEach, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key, listenForLangChanged: () => () => {} }));

import { FrameEditor } from '../../../src/domains/editor/boundary/frame/FrameEditor.js';

afterEach(() => document.body.replaceChildren());

it.each([['Enter', '{Enter}'], ['Space', ' ']])('choosingAFormInThePreviewOpensWith %s', async (_name, key) => {
    document.body.innerHTML = '<p data-cayu-field="form"></p>';
    const onAction = vi.fn();
    const editor = Object.assign(Object.create(FrameEditor.prototype), { options: { label: (text) => text, onAction } });
    editor._prepareField(document.querySelector('p'), { id: 'b1', type: 'form', data: {} }, { fields: { form: { kind: 'form' } } });
    screen.getByRole('button', { name: 'editor.chooseForm' }).focus();
    await userEvent.keyboard(key);
    expect(onAction.mock.calls).toEqual([['settings', 'b1']]);
});
