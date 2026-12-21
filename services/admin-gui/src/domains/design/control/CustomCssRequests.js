import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, put } from '../../../shared/services/Action.js';
import { loadPages } from '../../pages/control/PageControl.js';
import { loadHomePage, loadSite } from '../../settings/control/SettingsControl.js';

const CUSTOM_CSS = '/api/admin/settings/custom-css';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like audit)

/** The own CSS as saved (the card on the design page). */
export const loadCustomCss = createAsyncThunk('customCss/load', async (_, { rejectWithValue }) => {
    try {
        return (await get(CUSTOM_CSS)).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The page of the own CSS: the CSS, and the website, start page and pages for the preview. */
export const openCustomCss = createAsyncThunk('customCss/open', async (_, { rejectWithValue }) => {
    try {
        const [response, site, home, pages] = await Promise.all([get(CUSTOM_CSS), loadSite(), loadHomePage(), loadPages()]);
        return { saved: response.data, site, homeId: home?.pageId ?? null, pages };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** Saved: checked by the server, which makes the website again with custom.css or without it. */
export const saveCustomCss = createAsyncThunk('customCss/save', async (_, { getState, rejectWithValue }) => {
    try {
        return (await put(CUSTOM_CSS, getState().customCss.draft)).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
