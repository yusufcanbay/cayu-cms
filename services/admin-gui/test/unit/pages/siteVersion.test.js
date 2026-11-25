import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { changeSiteVersion, openSiteVersion } from '../../../src/domains/pages/control/SiteVersionRequests.js';

const STARTED = { started: true, since: '2026-11-25T08:00:00Z' };

const answer = (data) => Promise.resolve({ data });

describe('SiteVersionRequests', () => {
    beforeEach(() => {
        vi.clearAllMocks();
    });

    it('knowsWhetherANewVersionIsWorkedOn', async () => {
        apiGet.mockReturnValueOnce(answer(STARTED));
        await store.dispatch(openSiteVersion());
        expect(store.getState().siteVersion.version).toEqual(STARTED);

        apiGet.mockReturnValueOnce(Promise.reject(new Error('offline')));
        await store.dispatch(openSiteVersion());
        expect(store.getState().siteVersion.version).toBeNull();
    });

    it('callsTheRightWayAndStaysBusyUntilTheAdminStartsAgain', async () => {
        post.mockReturnValue(answer({}));
        await store.dispatch(changeSiteVersion({ change: 'start' }));
        await store.dispatch(changeSiteVersion({ change: 'online' }));
        await store.dispatch(changeSiteVersion({ change: 'back', name: 'Beiseite' }));
        expect(post.mock.calls).toEqual([['/api/admin/site-version'], ['/api/admin/site-version/online'],
            ['/api/admin/site-version/back', { name: 'Beiseite' }]]);
        expect(store.getState().siteVersion.busy).toBe(true);
    });

    it('saysWhyAChangeFailedAndCanBeTriedAgain', async () => {
        post.mockReturnValueOnce(Promise.reject(new Error('busy')));
        await store.dispatch(changeSiteVersion({ change: 'online' }));
        expect(store.getState().siteVersion).toMatchObject({ busy: false, error: { fallbackKey: 'errors.generic' } });
    });
});
