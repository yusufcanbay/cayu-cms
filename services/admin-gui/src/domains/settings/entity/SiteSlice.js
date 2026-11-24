import { createSlice } from '../../../libs/redux-toolkit.esm.js';

/**
 * The settings of the website (name, languages, footer …) and its start page, as last loaded or saved. Every page
 * of the admin loads them again when it opens (someone else may have changed them); the store makes sure all
 * elements then show the same.
 */
const siteSlice = createSlice({
    name: 'site',
    initialState: { site: null, homePageId: null },
    reducers: {
        siteLoaded: (state, { payload: site }) => {
            state.site = site;
        },
        homePageLoaded: (state, { payload: pageId }) => {
            state.homePageId = pageId;
        },
    },
});

export const { siteLoaded, homePageLoaded } = siteSlice.actions;
export default siteSlice.reducer;
