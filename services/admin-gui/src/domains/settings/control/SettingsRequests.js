import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadPages } from '../../pages/control/PageControl.js';
import { siteToSave } from '../entity/SettingsDraft.js';
import { loadHomePage, loadLanguages, loadSite, saveHomePage, saveSite } from './SettingsControl.js';

// own file next to SettingsControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** The website, the languages offered, the start page and the pages (into the pages slice). */
async function loadSettings(_, { rejectWithValue }) {
    try {
        const [site, languages, home] = await Promise.all([loadSite(), loadLanguages(), loadHomePage(), loadPages()]);
        return { site, languages, homePageId: home?.pageId ?? null };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
}

/** The settings page opened. */
export const openSettings = createAsyncThunk('settings/open', loadSettings);

/** The website was replaced while the page is open (an import): its settings anew, the page stays as it is drawn (with the report of the import). */
export const refreshSettings = createAsyncThunk('settings/refresh', loadSettings);

/**
 * The draft saved: the website, then the start page if another was chosen (each request builds the website anew) — never a draft of the
 * website before an import.
 */
export const saveSettings = createAsyncThunk('settings/save', async (_, { getState, rejectWithValue }) => {
    const { settings: { draft }, site } = getState();
    const homePageId = draft.homePageId || null;
    try {
        await saveSite(siteToSave(draft));
        if (homePageId !== site.homePageId) {
            await saveHomePage(homePageId);
        }
        return null;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
}, { condition: (_, { getState }) => !getState().settings.outdated });
