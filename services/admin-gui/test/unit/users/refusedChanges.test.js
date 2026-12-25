// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));

// every refusal here is a passkey confirmation the person cancelled: no error is shown
vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: true, fallbackKey }) }));

import { get as apiGet, put } from '../../../src/shared/services/Action.js';
import '../../../src/domains/users/boundary/UsersPage.js';

const USERS = '/api/admin/users';
const BEN = { id: 'u2', name: 'Ben', role: 'EDITOR', passkeys: 1, password: false, reviewer: false, areas: [], eventCategories: [] };

/** The people on the server; a change that is let through ends up here. */
let people;

const roleSelect = () => screen.findByRole('combobox', { name: 'users.roleOf' });
const reviewerBox = () => screen.findByRole('checkbox', { name: 'users.reviewerOf' });

/** How often the list was asked for: after a change it is loaded once more. */
const listLoads = () => apiGet.mock.calls.filter(([url]) => url === USERS).length;

/** The change made and the list loaded again. */
async function changedAndLoadedAgain(change) {
    const before = listLoads();
    await change();
    await waitFor(() => expect(listLoads()).toBe(before + 1));
}

beforeEach(() => {
    vi.clearAllMocks();
    people = [BEN];
    apiGet.mockImplementation(async (url) => ({ data: structuredClone(url === USERS ? people : []) }));
    document.body.appendChild(document.createElement('cayu-users-page'));
});

afterEach(() => {
    document.body.replaceChildren();
});

describe('a change in the list of people', () => {
    it('showsTheOldRoleAgainWhenTheConfirmationIsCancelled', async () => {
        put.mockRejectedValue(new Error('cancelled'));
        const select = await roleSelect();
        await changedAndLoadedAgain(() => userEvent.selectOptions(select, 'ADMIN'));
        await waitFor(() => expect(select.value).toBe('EDITOR'));
    });

    it('showsTheNewRoleOnceSavedAndTheOneOfTheServerAfterwards', async () => {
        put.mockImplementation(async (url, { role }) => { people = [{ ...BEN, role }]; });
        const select = await roleSelect();
        await changedAndLoadedAgain(() => userEvent.selectOptions(select, 'ADMIN'));
        await waitFor(() => expect(screen.getByText('users.reviewerAlways')).toBeTruthy());
        expect(select.value).toBe('ADMIN');
    });

    it('unticksMayReviewAgainWhenTheConfirmationIsCancelled', async () => {
        put.mockRejectedValue(new Error('cancelled'));
        const box = await reviewerBox();
        await changedAndLoadedAgain(() => userEvent.click(box));
        await waitFor(() => expect(box.checked).toBe(false));
    });
});
