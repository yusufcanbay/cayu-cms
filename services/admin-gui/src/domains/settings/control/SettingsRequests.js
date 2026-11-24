import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadPages } from '../../pages/control/PageControl.js';
import { siteToSave } from '../entity/SettingsDraft.js';
import { loadHomePage, loadLanguages, loadSite, saveHomePage, saveSite } from './SettingsControl.js';

// own file next to SettingsControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** The settings page opened: the website, the languages offered, the start page and the pages (into the pages slice). */
export const openSettings = createAsyncThunk('settings/open', async (_, { rejectWithValue }) => {
    try {
        const [site, languages, home] = await Promise.all([loadSite(), loadLanguages(), loadHomePage(), loadPages()]);
        return { site, languages, homePageId: home?.pageId ?? null };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The draft saved: the website, then the start page. */
export const saveSettings = createAsyncThunk('settings/save', async (_, { getState, rejectWithValue }) => {
    const { draft } = getState().settings;
    try {
        await saveSite(siteToSave(draft));
        await saveHomePage(draft.homePageId || null);
        return null;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
