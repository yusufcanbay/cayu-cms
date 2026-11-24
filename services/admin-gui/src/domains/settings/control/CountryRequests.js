import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { siteLanguages, typedCountry } from '../entity/CountryDraft.js';
import { loadCountry, loadCountryChoices, loadSite, loadTimeZones, saveCountry } from './SettingsControl.js';

// own file next to SettingsControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** The country as saved, all countries with their suggestions, all time zones, the languages of the website. */
export const openCountry = createAsyncThunk('country/open', async (_, { rejectWithValue }) => {
    try {
        const [country, choices, timeZones, site] = await Promise.all([loadCountry(), loadCountryChoices(), loadTimeZones(), loadSite()]);
        return { country, choices, timeZones, languages: siteLanguages(site) };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const saveCountryDraft = createAsyncThunk('country/save', async (_, { getState, rejectWithValue }) => {
    try {
        return await saveCountry(typedCountry(getState().country.draft));
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.country.invalid'));
    }
});
