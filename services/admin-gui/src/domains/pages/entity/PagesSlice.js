import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { PAGE_STATUS } from '../../../shared/contracts.js';

/** All pages and posts of the website, as last loaded; reloaded after anything that changes which are online. */
const pagesSlice = createSlice({
    name: 'pages',
    initialState: { list: [] },
    reducers: {
        pagesLoaded: (state, { payload: pages }) => {
            state.list = pages;
        },
    },
});

/** Pages not (completely) online: drafts and pages with changes not published yet. */
export const isNotOnline = (page) => page.status === PAGE_STATUS.DRAFT || page.unpublishedChanges === true;

/** The red number at "Seiten" in the navigation. */
export const notOnlineCount = (pages) => pages.filter(isNotOnline).length;

export const { pagesLoaded } = pagesSlice.actions;
export default pagesSlice.reducer;
