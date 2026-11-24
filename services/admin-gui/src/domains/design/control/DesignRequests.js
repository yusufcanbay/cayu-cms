import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadPages } from '../../pages/control/PageControl.js';
import { loadColors, loadDesign, loadHomePage, loadSite, loadThemes, saveDesign } from '../../settings/control/SettingsControl.js';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like audit)

/** The design as saved, the colours and themes to choose from; the website, the start page and the pages into their slices. */
export const openDesign = createAsyncThunk('design/open', async (_, { rejectWithValue }) => {
    try {
        const [design, colors, themes, site, home, pages] = await Promise.all([loadDesign(), loadColors(), loadThemes(), loadSite(),
            loadHomePage(), loadPages()]);
        return { design, colors, themes, site, homeId: home?.pageId ?? null, pages };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

export const saveDesignDraft = createAsyncThunk('design/save', async (_, { getState, rejectWithValue }) => {
    try {
        return await saveDesign(getState().design.draft);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
