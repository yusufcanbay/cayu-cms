import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, post, put } from '../../../shared/services/Action.js';
import { footerForSaving } from '../entity/FooterEdit.js';

// the footer of every page (ticket #45): only admins load, change and publish it — the server refuses anyone else

/** The draft of the footer and whether it differs from the one online. */
export const loadFooter = () => get('/api/admin/footer').then(response => response.data);
/** The components that may stand in the footer. */
export const loadFooterComponents = () => get('/api/admin/components/footer').then(response => response.data);

/** The footer as it is now, saved as the draft. Only when it was changed; left: as it was when the page beside it was left, with changes for sure. */
export const footerSaved = createAsyncThunk('editor/footerSave', async ({ footer }, { rejectWithValue }) => {
    try {
        const { data } = await put('/api/admin/footer', footerForSaving(footer));
        return data;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
}, { condition: ({ left }, { getState }) => left || getState().editor.footerDirty });

/** One save after the other (as the page's): an older one never overtakes a newer one. */
let saving = Promise.resolve();

export const saveFooterDraft = () => (dispatch, getState) => {
    const { page: beside, footer: asked, footerDirty } = getState().editor;
    saving = saving.then(() => {
        const { page, footer } = getState().editor;
        const left = footerDirty && page?.id !== beside.id;
        return dispatch(footerSaved({ footer: left ? asked : footer, left }));
    });
    return saving;
};

/** Resolves once no save of the footer is on its way. */
export const footerSaves = () => saving;

/** The draft of the footer online — the website is built anew; { build: false }: by the page published right after it (built once). */
export const footerPublished = createAsyncThunk('editor/footerPublish', async ({ build = true } = {}, { rejectWithValue }) => {
    try {
        const { data } = await post(build ? '/api/admin/footer/publish' : '/api/admin/footer/publish?build=false');
        return data;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
