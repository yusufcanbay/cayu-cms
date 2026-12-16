import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, put } from '../../../shared/services/Action.js';

const WAYS = '/api/admin/sign-in/ways';

// own file: the slices need these for their extraReducers (one file with the slice's actions would be a cycle, like audit)

/** A request that only says why it failed. */
const request = (type, run, fallbackKey) => createAsyncThunk(type, async (arg, api) => {
    try {
        return await run(arg, api);
    } catch (err) {
        return api.rejectWithValue(errorInfo(err, fallbackKey));
    }
});

/** Which ways to sign in are allowed besides a passkey: password + code, the login (admins only). */
export const openSignInWays = request('signInWays/open', async () => (await get(WAYS)).data, 'errors.load');

/** The switches as in the draft; switching a way off is refused while someone would have no way in left (their names in the error). */
export const saveSignInWays = request('signInWays/save', async (_, { getState }) => {
    const { draft } = getState().signInWays;
    return (await put(WAYS, { password: draft.password, oidc: draft.oidc })).data;
});
