import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openSettings, saveSettings } from '../control/SettingsRequests.js';
import { draftFromSite, withDefaultLanguage, withLanguage } from './SettingsDraft.js';

/** Text key of the message after saving. */
const SAVED = 'settings.saved';

/**
 * The settings page: the languages offered, the draft of the form (name, languages, start page, search engines) and
 * what saving said. Opened again, the draft starts from the website as loaded. error: what went wrong as data (errorInfo),
 * the page makes the words (infoText).
 */
const initialState = { loading: true, supported: [], easySupported: [], draft: null, exportRevisions: false, saving: false,
    message: null, error: null };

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
            .addCase(openSettings.fulfilled, (state, { payload: { site, languages, homePageId } }) => {
                state.loading = false;
                state.supported = languages.supported;
                state.easySupported = languages.easySupported;
                state.draft = draftFromSite(site, homePageId);
            })
            .addCase(openSettings.rejected, (state, { payload }) => {
                state.loading = false;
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
