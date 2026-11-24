import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openCountry, saveCountryDraft } from '../control/CountryRequests.js';
import { chosenCountry, copyCountry } from './CountryDraft.js';

/**
 * The card of the country: the draft, the countries and time zones to choose from, the languages of the website (for
 * the examples of dates). savedCode: the country just saved (the page names it in the message); error: errorInfo.
 */
const initialState = { loading: true, draft: null, choices: [], timeZones: [], languages: [], busy: false, savedCode: null, error: null,
    noSuggestion: false };

const countrySlice = createSlice({
    name: 'country',
    initialState,
    reducers: {
        countryChosen: (state, { payload: code }) => {
            const { draft, noSuggestion } = chosenCountry(state.choices, state.draft, code);
            state.draft = draft;
            state.noSuggestion = noSuggestion;
            state.savedCode = null;
            state.error = null;
        },
        /** Calling code or trunk prefix typed. */
        phoneChanged: (state, { payload }) => {
            Object.assign(state.draft.phone, payload);
        },
        /** Address order or time zone chosen. */
        countryDraftChanged: (state, { payload }) => {
            Object.assign(state.draft, payload);
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openCountry.pending, () => initialState)
            .addCase(openCountry.fulfilled, (state, { payload: { country, choices, timeZones, languages } }) => {
                Object.assign(state, { loading: false, draft: copyCountry(country), choices, timeZones, languages });
            })
            .addCase(openCountry.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveCountryDraft.pending, (state) => {
                state.busy = true;
                state.savedCode = null;
                state.error = null;
            })
            .addCase(saveCountryDraft.fulfilled, (state, { payload: saved }) => {
                Object.assign(state, { busy: false, draft: copyCountry(saved), noSuggestion: false, savedCode: saved.code });
            })
            .addCase(saveCountryDraft.rejected, (state, { payload }) => {
                state.busy = false;
                state.error = payload;
            });
    },
});

export const { countryChosen, phoneChanged, countryDraftChanged } = countrySlice.actions;
export default countrySlice.reducer;
