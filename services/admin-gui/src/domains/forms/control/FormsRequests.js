import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadSite } from '../../settings/control/SettingsControl.js';
import { contactForm } from '../entity/ContactForm.js';
import { createForm, loadBlocked, loadForms } from './FormControl.js';

// own file next to FormControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** All forms, and how much spam each held off (extra: without it the list still shows). */
export const openForms = createAsyncThunk('forms/open', async (_, { rejectWithValue }) => {
    // the count of held-off spam is extra: a failure only leaves the numbers out
    const blocked = loadBlocked().catch(() => ({}));
    try {
        const [forms, counts] = await Promise.all([loadForms(), blocked]);
        return { forms, blocked: counts };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** A new form as a contact form in the default language: its id (the page opens it); one at a time (a double click). texts: see ContactForm. */
export const createContactForm = createAsyncThunk('forms/create', async (texts, { rejectWithValue }) => {
    try {
        const site = await loadSite();
        const form = await createForm(contactForm(site.defaultLanguage, texts));
        return form.id;
    } catch (err) {
        // the server refuses a new form only for its recipient: the one thing typed
        return rejectWithValue(errorInfo(err, 'forms.recipientInvalid'));
    }
}, { condition: (_, { getState }) => !getState().forms.creating });
