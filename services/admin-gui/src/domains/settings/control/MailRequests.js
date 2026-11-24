import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { typedMail } from '../entity/MailDraft.js';
import { loadMail, loadWarnings, resetMail, saveMail, saveWarnings, testMail } from './SettingsControl.js';

// own file next to SettingsControl: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** Text key when a mail setting is refused without a text of its own. */
const INVALID = 'settings.mail.invalid';

/** The mail server as saved and where warnings go. */
export const openMail = createAsyncThunk('mail/open', async (_, { rejectWithValue }) => {
    try {
        const [saved, warnings] = await Promise.all([loadMail(), loadWarnings()]);
        return { saved, warnings };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const saveMailServer = createAsyncThunk('mail/save', async (_, { getState, rejectWithValue }) => {
    const { draft, password } = getState().mail;
    try {
        return await saveMail(typedMail(draft, password));
    } catch (err) {
        return rejectWithValue(errorInfo(err, INVALID));
    }
});

/** Back to the mail server of the installation. */
export const resetMailServer = createAsyncThunk('mail/reset', async (_, { rejectWithValue }) => {
    try {
        return await resetMail();
    } catch (err) {
        return rejectWithValue(errorInfo(err, INVALID));
    }
});

/** A test mail with what is typed (before saving), to the address typed below. */
export const sendTestMail = createAsyncThunk('mail/test', async (_, { getState, rejectWithValue }) => {
    const { draft, password, to } = getState().mail;
    try {
        const result = await testMail({ settings: typedMail(draft, password), to: to.trim() });
        return { testMode: result.testMode, to: to.trim() };
    } catch (err) {
        return rejectWithValue(errorInfo(err, INVALID));
    }
});

export const saveWarningsTo = createAsyncThunk('mail/warnings', async (_, { getState, rejectWithValue }) => {
    const { warnings } = getState().mail;
    try {
        return await saveWarnings({ to: warnings.to.trim() });
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'settings.mail.warningsInvalid'));
    }
});
