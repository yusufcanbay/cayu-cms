import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, post, put, remove } from '../../../shared/services/Action.js';
import { typedOidc } from '../entity/OidcDraft.js';

const OIDC = '/api/admin/settings/oidc';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like audit)

/** A request that only says why it failed. */
const request = (type, run, fallbackKey) => createAsyncThunk(type, async (arg, api) => {
    try {
        return await run(arg, api);
    } catch (err) {
        return api.rejectWithValue(errorInfo(err, fallbackKey));
    }
});

/** The login people may sign in with (OIDC, #33): as saved — or as the installation gives it. */
export const openOidc = request('oidc/open', async () => (await get(OIDC)).data, 'errors.load');

/** The login as typed; an empty secret keeps the saved one. */
export const saveOidc = request('oidc/save', async (_, { getState }) => {
    const { draft, secret } = getState().oidcSettings;
    return (await put(OIDC, typedOidc(draft, secret))).data;
}, 'users.oidc.invalid');

/** No login set up here any more. */
export const resetOidc = request('oidc/reset', async () => (await remove(OIDC)).data, 'users.oidc.invalid');

/** Whether the login answers at the address as typed and names itself by it — before saving. */
export const checkOidc = request('oidc/check', async (_, { getState }) => {
    const { draft, secret } = getState().oidcSettings;
    return (await post(`${OIDC}/test`, typedOidc(draft, secret))).data;
}, 'users.oidc.invalid');
