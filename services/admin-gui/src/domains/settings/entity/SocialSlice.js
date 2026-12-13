import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openSocial, saveSocial } from '../control/SocialRequests.js';
import { OTHER, addressTyped, socialRow } from './social.js';

/** The card of the social media links in the settings: the rows of the draft ({ platform, url, chosen }), what saving said (text key), error: errorInfo. */
const initialState = { loading: true, rows: [], saving: false, message: null, error: null };

const socialSlice = createSlice({
    name: 'social',
    initialState,
    reducers: {
        socialRowAdded: (state) => {
            state.rows.push({ platform: OTHER, url: '', chosen: false });
        },
        socialAddressTyped: (state, { payload: { index, url } }) => {
            state.rows[index] = addressTyped(state.rows[index], url);
        },
        socialPlatformChosen: (state, { payload: { index, platform } }) => {
            state.rows[index] = { ...state.rows[index], platform, chosen: true };
        },
        socialRowRemoved: (state, { payload: index }) => {
            state.rows.splice(index, 1);
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openSocial.pending, () => initialState)
            .addCase(openSocial.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.rows = payload.map(socialRow);
            })
            .addCase(openSocial.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveSocial.pending, (state) => {
                state.saving = true;
                state.message = null;
                state.error = null;
            })
            .addCase(saveSocial.fulfilled, (state, { payload }) => {
                state.saving = false;
                state.rows = payload.map(socialRow);
                state.message = 'settings.social.saved';
            })
            .addCase(saveSocial.rejected, (state, { payload }) => {
                state.saving = false;
                state.error = payload;
            });
    },
});

export const { socialRowAdded, socialAddressTyped, socialPlatformChosen, socialRowRemoved } = socialSlice.actions;
export default socialSlice.reducer;
