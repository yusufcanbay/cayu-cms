// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({
    get: (key, params) => params ? `${key}(${JSON.stringify(params)})` : key,
}));

// the server: what it says about the launch, and how often the website was put online
const server = vi.hoisted(() => ({ legal: [], launches: 0 }));
vi.mock('../../../src/domains/pages/control/PageControl.js', async (original) => ({
    ...await original(),
    loadLaunch: async () => ({ pending: true, legal: server.legal }),
    launchSite: async () => {
        server.launches++;
        return { published: 2 };
    },
    // the page list, loaded again after going online: not looked at here
    loadPages: async () => [],
    loadSite: async () => null,
    loadHomePage: async () => null,
}));

import '../../../src/domains/pages/boundary/SiteLaunch.js';

const IMPRINT = { id: 'imprint', title: 'Impressum' };
const PRIVACY = { id: 'privacy', title: 'Datenschutz' };

/** The card with these legal pages. */
async function mountWith(legal) {
    Object.assign(server, { legal, launches: 0 });
    document.body.appendChild(document.createElement('cayu-site-launch'));
    // the card of the test before is still in the store until the new answer is there
    await waitFor(() => expect(screen.getAllByText(/siteLaunch\.(done|toFill)/).map(state => state.textContent))
        .toEqual(legal.map(page => page.complete ? 'siteLaunch.done' : 'siteLaunch.toFill')));
}

const launch = () => userEvent.click(screen.getByRole('button', { name: 'siteLaunch.launch' }));

describe('putting the website online', () => {

    afterEach(() => {
        document.body.innerHTML = '';
    });

    it('asksWithTheOpenPageAndStaysOfflineOnCancel', async () => {
        await mountWith([{ ...IMPRINT, complete: true }, { ...PRIVACY, complete: false }]);
        await launch();
        const question = screen.getByRole('alertdialog').textContent;
        expect(question).toContain('Datenschutz');
        expect(question).not.toContain('Impressum');
        await userEvent.click(screen.getByRole('button', { name: 'common.cancel' }));
        expect(screen.queryByRole('alertdialog')).toBeNull();
        expect(server.launches).toBe(0);
    });

    it('goesOnlineWithOpenPagesOnceConfirmed', async () => {
        await mountWith([{ ...IMPRINT, complete: false }, { ...PRIVACY, complete: false }]);
        await launch();
        expect(server.launches).toBe(0);
        await userEvent.click(screen.getByRole('button', { name: 'siteLaunch.openConfirm' }));
        await waitFor(() => expect(server.launches).toBe(1));
    });

    it('goesOnlineWithoutAQuestionWhenAllLegalPagesAreFilledIn', async () => {
        await mountWith([{ ...IMPRINT, complete: true }, { ...PRIVACY, complete: true }]);
        await launch();
        await waitFor(() => expect(server.launches).toBe(1));
        expect(screen.queryByRole('alertdialog')).toBeNull();
    });
});
