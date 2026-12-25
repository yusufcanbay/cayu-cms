// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key, listenForLangChanged: () => () => {} }));
vi.mock('../../../src/shared/services/Action.js', async (importOriginal) => ({ ...await importOriginal(), get: vi.fn(async () => ({ data: [] })), put: vi.fn(), post: vi.fn(),
    remove: vi.fn() }));

import store from '../../../src/store/Store.js';
import { confirmDialog } from '../../../src/shared/components/ConfirmDialog.js';
import { holdDialog } from '../../../src/shared/components/Dialog.js';
import { dateCategoriesOpened } from '../../../src/domains/users/entity/UsersSlice.js';
import '../../../src/domains/users/boundary/DateCategoriesDialog.js';

const byId = (id) => document.getElementById(id);
/** Out of reach for the keyboard and for screen readers. */
const outOfReach = (element) => element.closest('[inert]') !== null;
const ask = () => confirmDialog({ title: 'Sicher?', text: '', confirmLabel: 'Ja' });

beforeEach(() => {
    document.body.innerHTML = `
        <nav id="nav" inert></nav>
        <main id="page"><button id="opener">Öffnen</button><div id="place"></div></main>`;
    byId('opener').focus();
});

afterEach(() => document.body.replaceChildren());

describe('an open dialog', () => {
    it('keepsTheKeyboardInItselfAndGivesThePageBackAfterwards', async () => {
        const answer = ask();
        expect(outOfReach(byId('opener'))).toBe(true);
        expect(outOfReach(screen.getByRole('alertdialog'))).toBe(false);
        await userEvent.keyboard('{Escape}');
        expect(await answer).toBeFalsy();
        expect(outOfReach(byId('opener'))).toBe(false);
        expect(document.activeElement).toBe(byId('opener'));
        // what was out of reach before stays so
        expect(byId('nav').hasAttribute('inert')).toBe(true);
    });

    it('insideThePageKeepsWhatIsAroundItOutOfReach', () => {
        const dialog = byId('place').appendChild(document.createElement('div'));
        const release = holdDialog(dialog, () => {});
        expect(outOfReach(byId('opener'))).toBe(true);
        expect(outOfReach(dialog)).toBe(false);
        dialog.remove();
        release();
        expect(outOfReach(byId('opener'))).toBe(false);
    });

    it('isItselfOutOfReachWhileAQuestionIsAboveIt', async () => {
        const dialog = byId('place').appendChild(document.createElement('div'));
        const release = holdDialog(dialog, () => {});
        const answer = ask();
        expect(outOfReach(dialog)).toBe(true);
        await userEvent.keyboard('{Escape}');
        await answer;
        expect(outOfReach(dialog)).toBe(false);
        expect(outOfReach(byId('opener'))).toBe(true);
        release();
    });

    it('hasTheFocusAlsoWithNothingToChoose', () => {
        store.dispatch(dateCategoriesOpened({ id: 'u1', name: 'Ben', eventCategories: [] }));
        const dialog = byId('place').appendChild(document.createElement('cayu-date-categories-dialog'));
        expect(dialog.contains(document.activeElement)).toBe(true);
    });
});
