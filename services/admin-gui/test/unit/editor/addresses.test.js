import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { refreshAddresses, saveAddressField } from '../../../src/domains/editor/control/EditorRequests.js';

const PRACTICE = { id: 'a1', main: true, pages: ['p1'], name: 'Praxis', phone: '030 1', city: 'Berlin' };

const addresses = () => store.getState().editor.addresses;

/** An answer that comes when the test says so. */
function late() {
    const answer = {};
    answer.promise = new Promise((resolve) => { answer.resolve = resolve; });
    return answer;
}

describe('the fields of an address', () => {
    beforeEach(async () => {
        vi.clearAllMocks();
        apiGet.mockResolvedValue({ data: [PRACTICE] });
        // the server answers the fields; where the address is shown comes with the list
        put.mockImplementation(async (url, body) => ({ data: { id: 'a1', main: true, ...body } }));
        await store.dispatch(refreshAddresses());
    });

    it('twoChangedQuicklyAreBothSaved', async () => {
        await Promise.all([store.dispatch(saveAddressField({ addressId: 'a1', field: 'phone', value: ' 030 2 ' })),
            store.dispatch(saveAddressField({ addressId: 'a1', field: 'city', value: 'Potsdam' }))]);
        expect(put.mock.calls.map(([url]) => url)).toEqual(['/api/admin/addresses/a1', '/api/admin/addresses/a1']);
        expect(put.mock.calls[1][1]).toMatchObject({ name: 'Praxis', phone: '030 2', city: 'Potsdam' });
        expect(addresses()).toMatchObject([{ name: 'Praxis', phone: '030 2', city: 'Potsdam', pages: ['p1'] }]);
    });

    it('oneRefusedDoesNotStopTheNext', async () => {
        put.mockRejectedValueOnce(new Error('400'));
        const [refused, saved] = await Promise.all([store.dispatch(saveAddressField({ addressId: 'a1', field: 'phone', value: 'x' })),
            store.dispatch(saveAddressField({ addressId: 'a1', field: 'city', value: 'Potsdam' }))]);
        expect(refused.error).toBeDefined();
        expect(saved.error).toBeUndefined();
        expect(addresses()).toMatchObject([{ phone: '030 1', city: 'Potsdam' }]);
    });

    it('anOlderListAnsweredLastDoesNotReplaceTheNewerOne', async () => {
        const [older, newer] = [late(), late()];
        apiGet.mockReturnValueOnce(older.promise).mockReturnValueOnce(newer.promise);
        const requests = [store.dispatch(refreshAddresses()), store.dispatch(refreshAddresses())];
        newer.resolve({ data: [{ ...PRACTICE, city: 'Potsdam' }] });
        older.resolve({ data: [PRACTICE] });
        await Promise.all(requests);
        expect(addresses()[0].city).toBe('Potsdam');
    });
});
