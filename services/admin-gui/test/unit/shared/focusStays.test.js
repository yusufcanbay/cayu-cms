// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key, values) => [key, ...Object.values(values ?? {})].join(' '), listenForLangChanged: () => () => {} }));

vi.mock('../../../src/shared/services/Action.js', async (importOriginal) => ({ ...await importOriginal(), get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn() }));

import { get as apiGet, remove } from '../../../src/shared/services/Action.js';
import '../../../src/shared/components/Field/CayuInput.js';
import '../../../src/shared/components/Field/CayuSelect.js';
import '../../../src/domains/menu/boundary/MenuPage.js';
import '../../../src/domains/registrations/boundary/RegistrationsPage.js';
import '../../../src/domains/forms/boundary/FormBuilderPage.js';

const SITE = { name: 'Praxis', defaultLanguage: 'de', languages: ['de'], easyLanguages: [] };
const focused = () => document.activeElement;

function serve(answers) {
    apiGet.mockImplementation(async (url) => ({ data: structuredClone({ '/api/admin/settings/site': SITE, ...answers }[url] ?? []) }));
}

beforeEach(() => vi.clearAllMocks());
afterEach(() => document.body.replaceChildren());

describe('the focus in the menu', () => {
    const entry = (label) => ({ pageId: null, url: '/x', labels: { de: label }, level: 0 });
    const labels = () => [...document.querySelectorAll('input[id*="-label-"]')].map(input => input.value);
    const button = (name) => screen.getByRole('button', { name });
    /** The entry (its label) the focused button belongs to. */
    const at = () => focused().closest('li')?.querySelector('input[id*="-label-"]').value;

    beforeEach(async () => {
        serve({ '/api/admin/menus/MAIN': [entry('Start'), entry('Team'), entry('Kontakt')] });
        document.body.appendChild(document.createElement('cayu-menu-page'));
        await waitFor(() => expect(labels()).toEqual(['Start', 'Team', 'Kontakt']));
    });

    it('goesAlongWithTheEntryMoved', async () => {
        await userEvent.click(button('editor.entryDown 1'));
        expect(labels()).toEqual(['Team', 'Start', 'Kontakt']);
        expect(at()).toBe('Start');
        expect(focused()).toBe(button('editor.entryDown 2'));
    });

    it('goesToAnotherButtonOfTheEntryWhereItsOwnIsLocked', async () => {
        await userEvent.click(button('editor.entryDown 2'));
        expect(at()).toBe('Team');
        // the last one: further down it does not go
        expect(button('editor.entryDown 3').disabled).toBe(true);
        expect(focused().disabled).toBe(false);
    });

    it('goesAlongWhenAnEntryBecomesASubEntryAndBack', async () => {
        await userEvent.click(button(/menu\.indent 2/));
        expect(at()).toBe('Team');
        await userEvent.click(button(/menu\.outdent 2/));
        expect(at()).toBe('Team');
    });

    it('goesToTheNextEntryWhenOneIsRemovedAndToAddAfterTheLast', async () => {
        await userEvent.click(button('editor.entryRemove 1'));
        expect(at()).toBe('Team');
        await userEvent.click(button('editor.entryRemove 2'));
        expect(at()).toBe('Team');
        await userEvent.click(button('editor.entryRemove 1'));
        expect(focused()).toBe(button('editor.entryAdd'));
    });
});

describe('the focus in the registrations', () => {
    const COURSE = { eventId: 'e1', titles: { de: 'Kurs' }, startDate: '2030-05-04', endDate: '2030-05-04', places: 2, confirmed: 1, pending: 0, waiting: 0,
        days: [{ day: '2030-05-04', taken: 1 }] };
    const ANNA = { id: 'r1', name: 'Anna', email: 'anna@example.org', persons: 1, days: [], status: 'CONFIRMED', dateCreated: '2030-05-01T10:00:00Z' };
    const title = () => screen.findByRole('heading', { name: 'Kurs' });

    beforeEach(async () => {
        serve({ '/api/admin/registrations': [COURSE], '/api/admin/registrations/e1': { event: COURSE, registrations: [ANNA] } });
        document.body.appendChild(document.createElement('cayu-registrations-page'));
        await userEvent.click(await screen.findByRole('button', { name: 'registrations.showOf Kurs' }));
        await title();
    });

    it('goesToTheDateOpenedAndBackToItsButton', async () => {
        expect(focused()).toBe(await title());
        await userEvent.click(screen.getByRole('button', { name: /registrations\.back/ }));
        expect(focused()).toBe(screen.getByRole('button', { name: 'registrations.showOf Kurs' }));
    });

    it('goesToTheTitleOnceSomeoneIsRemoved', async () => {
        await userEvent.click(screen.getByRole('button', { name: 'registrations.removeOf Anna' }));
        serve({ '/api/admin/registrations': [COURSE], '/api/admin/registrations/e1': { event: COURSE, registrations: [] } });
        remove.mockResolvedValue({});
        await userEvent.click(within(screen.getByRole('alertdialog')).getByRole('button', { name: 'registrations.remove' }));
        await screen.findByText('registrations.nobody');
        expect(focused()).toBe(await title());
    });
});

describe('the form builder', () => {
    const FORM = { id: 'f1', name: 'Termin', recipientEmail: 'praxis@example.org', targets: [], definition: { fields: [{ id: 'name', type: 'text', label: { de: 'Name' } }] } };
    const nameButton = () => screen.findByRole('button', { name: /Termin|Neu/ });

    beforeEach(async () => {
        serve({ '/api/admin/forms/f1': FORM });
        const page = document.createElement('cayu-form-builder-page');
        page.onBeforeEnter({ params: { id: 'f1' }, search: '' });
        document.body.appendChild(page);
        await userEvent.click(await nameButton());
        await waitFor(() => expect(focused().tagName).toBe('INPUT'));
    });

    it('givesTheFocusBackToTheNameAfterEnter', async () => {
        await userEvent.clear(focused());
        await userEvent.type(focused(), 'Neu{Enter}');
        const button = await nameButton();
        expect(button.textContent).toContain('Neu');
        expect(focused()).toBe(button);
    });

    it('givesTheFocusBackToTheNameAfterEscapeAndKeepsTheOldOne', async () => {
        await userEvent.type(focused(), 'xx{Escape}');
        const button = await nameButton();
        expect(button.textContent.trim()).toBe('Termin');
        expect(focused()).toBe(button);
    });

    it('leavesTheFocusWhereElseWasClicked', async () => {
        const elsewhere = document.getElementById('cayu-fb-submit');
        await userEvent.click(elsewhere);
        await nameButton();
        expect(focused()).toBe(elsewhere);
    });

    it('hasEveryIdOnlyOnce', () => {
        const ids = [...document.querySelectorAll('[id]')].map(element => element.id);
        expect(ids.filter((id, index) => ids.indexOf(id) !== index)).toEqual([]);
    });
});
