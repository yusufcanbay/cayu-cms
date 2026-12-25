// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: true, fallbackKey }) }));

import { get as apiGet } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { loadUsers } from '../../../src/domains/users/control/UsersRequests.js';
import '../../../src/domains/users/boundary/UsersPage.js';

const USERS = '/api/admin/users';
const person = (id, name) => ({ id, name, role: 'EDITOR', passkeys: 1, password: false, reviewer: false, areas: [], eventCategories: [] });
const ANNA = person('u1', 'Anna');
const BEN = person('u2', 'Ben');
const CEM = person('u3', 'Cem');

/** The people on the server. */
let people;

const header = (name) => screen.getByText(name).closest('button');
const openOnes = () => [ANNA, BEN, CEM].filter(({ name }) => screen.queryByText(name) && header(name).getAttribute('aria-expanded') === 'true').map(({ name }) => name);

beforeEach(async () => {
    people = [ANNA, BEN, CEM];
    apiGet.mockImplementation(async (url) => ({ data: structuredClone(url === USERS ? people : []) }));
    document.body.appendChild(document.createElement('cayu-users-page'));
    await screen.findByText('Ben');
});

afterEach(() => document.body.replaceChildren());

/** Someone was removed: the list comes again without them. */
async function without(gone) {
    people = people.filter(({ id }) => id !== gone.id);
    await store.dispatch(loadUsers());
    await waitFor(() => expect(screen.queryByText(gone.name)).toBeNull());
}

describe('the opened details in the list of people', () => {
    it('stayWithThePersonWhenSomeoneAboveIsRemoved', async () => {
        await userEvent.click(header('Ben'));
        await without(ANNA);
        expect(openOnes()).toEqual(['Ben']);
    });

    it('doNotOpenTheNextPersonWhenTheOpenedOneIsRemoved', async () => {
        await userEvent.click(header('Ben'));
        await without(BEN);
        expect(openOnes()).toEqual([]);
    });

    it('stayClosedOnceClosed', async () => {
        await userEvent.click(header('Ben'));
        await userEvent.click(header('Ben'));
        await store.dispatch(loadUsers());
        expect(openOnes()).toEqual([]);
    });
});
