import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadSiteVersion, putSiteVersionBack, putSiteVersionOnline, startSiteVersion } from './PageControl.js';

// own file next to PageControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** Whether a new version of the website is worked on beside the one online: { started, since }. */
export const openSiteVersion = createAsyncThunk('siteVersion/open', async () => loadSiteVersion());

/** What the buttons do: each replaces the website the admin shows. */
const CHANGES = {
    start: () => startSiteVersion(),
    online: () => putSiteVersionOnline(),
    back: (name) => putSiteVersionBack(name),
};

/** A new version started, put online, or put aside as an own template named name and the website online back. */
export const changeSiteVersion = createAsyncThunk('siteVersion/change', async ({ change, name }, { rejectWithValue }) => {
    try {
        return await CHANGES[change](name);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
