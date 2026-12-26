import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadHomePage, loadPages, loadSite } from '../../pages/control/PageControl.js';
import { normalize } from '../entity/FormModel.js';
import { deleteForm, loadForm, saveForm } from './FormControl.js';

// own file next to FormControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** The form, always in steps; the website, its pages and the start page go into their slices on the way (links, privacy page). */
export const openFormBuilder = createAsyncThunk('formBuilder/open', async (id, { rejectWithValue }) => {
    try {
        const [form, site] = await Promise.all([loadForm(id), loadSite(), loadPages(), loadHomePage()]);
        return { form: { ...form, definition: normalize(form.definition) }, site };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The form as edited, saved as a whole; the server checks everything again — and refuses when somebody else saved it since (version). */
export const saveFormDraft = createAsyncThunk('formBuilder/save', async (_, { getState, rejectWithValue }) => {
    const { form } = getState().formBuilder;
    try {
        const saved = await saveForm(form.id, { name: form.name, recipientEmail: form.recipientEmail, definition: form.definition, version: form.version });
        return { ...saved, definition: normalize(saved.definition) };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'forms.invalid'));
    }
});

/** The form deleted (refused while a page still uses it). */
export const removeForm = createAsyncThunk('formBuilder/remove', async (_, { getState, rejectWithValue }) => {
    try {
        await deleteForm(getState().formBuilder.form.id);
        return null;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
