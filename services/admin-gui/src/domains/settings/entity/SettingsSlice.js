import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openSettings, refreshSettings, saveSettings } from '../control/SettingsRequests.js';
import { draftFromSite, withDefaultLanguage, withLanguage } from './SettingsDraft.js';

/** Text key of the message after saving. */
const SAVED = 'settings.saved';

/**
 * The settings page: the languages offered, the draft of the form (name, languages, start page, search engines) and
 * what saving said. Opened again, the draft starts from the website as loaded. error: what went wrong as data (errorInfo),
 * the page makes the words (infoText). outdated: the website was replaced, the draft is still the one before — it must not be saved.
 */
const initialState = { loading: true, supported: [], easySupported: [], draft: null, exportRevisions: false, saving: false, outdated: false,
    message: null, error: null };

/** What the server says about the website, and the draft from it. */
const loaded = (state, { payload: { site, languages, homePageId } }) => {
    Object.assign(state, { loading: false, outdated: false, supported: languages.supported, easySupported: languages.easySupported,
        draft: draftFromSite(site, homePageId) });
};

const settingsSlice = createSlice({
    name: 'settings',
    initialState,
    reducers: {
        /** Name, start page or search engines changed in the form. */
        draftChanged: (state, { payload }) => {
            Object.assign(state.draft, payload);
        },
        languageToggled: (state, { payload: { list, code, on } }) => {
            state.draft = withLanguage(state.draft, list, code, on);
        },
        defaultLanguageChosen: (state, { payload: code }) => {
            state.draft = withDefaultLanguage(state.draft, code);
        },
        exportRevisionsChosen: (state, { payload: on }) => {
            state.exportRevisions = on;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openSettings.pending, () => initialState)
            .addCase(openSettings.fulfilled, loaded)
            .addCase(openSettings.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(refreshSettings.pending, (state) => {
                Object.assign(state, { outdated: true, message: null, error: null });
            })
            .addCase(refreshSettings.fulfilled, loaded)
            .addCase(refreshSettings.rejected, (state, { payload }) => {
                state.error = payload;
            })
            .addCase(saveSettings.pending, (state) => {
                state.saving = true;
                state.message = null;
                state.error = null;
            })
            .addCase(saveSettings.fulfilled, (state) => {
                state.saving = false;
                state.message = SAVED;
            })
            .addCase(saveSettings.rejected, (state, { payload }) => {
                state.saving = false;
                state.error = payload;
            });
    },
});

export const { draftChanged, languageToggled, defaultLanguageChosen, exportRevisionsChosen } = settingsSlice.actions;
export default settingsSlice.reducer;
