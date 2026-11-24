import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { deletePage, loadHomePage, loadPages, loadSite, publishPage, unpublishPage } from './PageControl.js';

// own file next to PageControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** The list of pages: the pages, the website and the start page go into their slices on the way. */
export const openPageList = createAsyncThunk('pageList/open', async (_, { rejectWithValue }) => {
    try {
        await Promise.all([loadPages(), loadSite(), loadHomePage()]);
        return null;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** What the buttons of a row do, and the text after it. */
const ACTIONS = {
    publish: { run: publishPage, done: 'pages.publish.done' },
    unpublish: { run: unpublishPage, done: 'pages.unpublish.done' },
    delete: { run: deletePage, done: 'pages.delete.done' },
};

/** A page put online, taken offline or deleted, then the list loaded again (also the start page); title: for the message. */
export const runPageAction = createAsyncThunk('pageList/action', async ({ action, id, title }, { dispatch, rejectWithValue }) => {
    try {
        await ACTIONS[action].run(id);
        dispatch(openPageList());
        return { key: ACTIONS[action].done, values: { title } };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
