import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openMail, resetMailServer, saveMailServer, saveWarningsTo, sendTestMail } from '../control/MailRequests.js';
import { warningsSavedMessage, withSecurity } from './MailDraft.js';

/**
 * The card of the mail server: as saved, the draft, the password typed (never the saved one: the server does not send
 * it; emptied after saving), the address of the test mail, where warnings go. message: { key, values }; error: errorInfo.
 */
const initialState = { loading: true, saved: null, draft: null, password: '', to: '', warnings: null, busy: false, message: null, error: null };

/** The mail server as the server answered: saved, draft from it, password field empty again. */
function savedAs(state, saved, key) {
    state.busy = false;
    state.saved = saved;
    state.draft = { ...saved };
    state.password = '';
    state.message = { key, values: {} };
}

function started(state) {
    state.busy = true;
    state.message = null;
    state.error = null;
}

function failed(state, { payload }) {
    state.busy = false;
    state.error = payload;
}

const mailSlice = createSlice({
    name: 'mail',
    initialState,
    reducers: {
        /** Host, port, user name or sender typed. */
        mailDraftChanged: (state, { payload }) => {
            Object.assign(state.draft, payload);
        },
        securityChosen: (state, { payload: security }) => {
            state.draft = withSecurity(state.draft, security);
        },
        passwordTyped: (state, { payload }) => {
            state.password = payload;
        },
        testAddressTyped: (state, { payload }) => {
            state.to = payload;
        },
        warningsAddressTyped: (state, { payload }) => {
            state.warnings.to = payload;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openMail.pending, () => initialState)
            .addCase(openMail.fulfilled, (state, { payload: { saved, warnings } }) => {
                state.loading = false;
                state.saved = saved;
                state.draft = { ...saved };
                state.warnings = warnings;
            })
            .addCase(openMail.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveMailServer.pending, started)
            .addCase(saveMailServer.fulfilled, (state, { payload }) => savedAs(state, payload, 'settings.mail.saved'))
            .addCase(saveMailServer.rejected, failed)
            .addCase(resetMailServer.pending, started)
            .addCase(resetMailServer.fulfilled, (state, { payload }) => savedAs(state, payload, 'settings.mail.resetDone'))
            .addCase(resetMailServer.rejected, failed)
            .addCase(sendTestMail.pending, started)
            .addCase(sendTestMail.fulfilled, (state, { payload: { testMode, to } }) => {
                state.busy = false;
                let key = 'settings.mail.tested';
                if (testMode) {
                    key = 'settings.mail.testedInTestMode';
                }
                state.message = { key, values: { to } };
            })
            .addCase(sendTestMail.rejected, failed)
            .addCase(saveWarningsTo.pending, started)
            .addCase(saveWarningsTo.fulfilled, (state, { payload: warnings }) => {
                state.busy = false;
                state.warnings = warnings;
                state.message = warningsSavedMessage(warnings);
            })
            .addCase(saveWarningsTo.rejected, failed);
    },
});

export const { mailDraftChanged, securityChosen, passwordTyped, testAddressTyped, warningsAddressTyped } = mailSlice.actions;
export default mailSlice.reducer;
