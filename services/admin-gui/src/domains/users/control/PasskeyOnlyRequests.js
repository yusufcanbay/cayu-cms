import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, put } from '../../../shared/services/Action.js';

const PASSKEY_ONLY = '/api/admin/sign-in/passkey-only';

// own file: the slices need these for their extraReducers (one file with the slice's actions would be a cycle, like audit)

/** A request that only says why it failed. */
const request = (type, run, fallbackKey) => createAsyncThunk(type, async (arg, api) => {
    try {
        return await run(arg, api);
    } catch (err) {
        return api.rejectWithValue(errorInfo(err, fallbackKey));
    }
});

/** Whether signing in works only with a passkey (admins only). */
export const openPasskeyOnly = request('passkeyOnly/open', async () => (await get(PASSKEY_ONLY)).data, 'errors.load');

/** The switch as in the draft; switching on is refused while someone has no passkey (their names in the error). */
export const savePasskeyOnly = request('passkeyOnly/save', async (_, { getState }) => {
    const { draft } = getState().passkeyOnly;
    return (await put(PASSKEY_ONLY, { enabled: draft.enabled })).data;
});
