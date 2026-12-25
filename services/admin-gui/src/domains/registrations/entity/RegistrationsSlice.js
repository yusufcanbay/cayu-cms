import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadRegistrationDetails, loadRegistrations, removeRegistration } from '../control/RegistrationsRequests.js';

/**
 * The registrations for dates (ticket #31): the dates with registration (list) and, when one is opened, its people (details: { event, registrations }).
 * message { key, values }, error: errorInfo; listRequest, detailsRequest: what was asked for last — only its answer counts.
 */
const initialState = { loading: true, list: [], openId: null, details: null, loadingDetails: false, message: null, error: null, listRequest: null, detailsRequest: null };

const registrationsSlice = createSlice({
    name: 'registrations',
    initialState,
    reducers: {
        /** The people of a date shown (its id) — or (null) back to the list of dates. */
        registrationsOpened: (state, { payload: eventId }) => {
            Object.assign(state, { openId: eventId, details: null, loadingDetails: false, detailsRequest: null, message: null, error: null });
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadRegistrations.pending, (state, { meta }) => {
                state.listRequest = meta.requestId;
            })
            .addCase(loadRegistrations.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId === state.listRequest) {
                    Object.assign(state, { loading: false, list: payload });
                }
            })
            .addCase(loadRegistrations.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.listRequest) {
                    Object.assign(state, { loading: false, error: payload });
                }
            })
            .addCase(loadRegistrationDetails.pending, (state, { meta }) => {
                Object.assign(state, { loadingDetails: true, detailsRequest: meta.requestId });
            })
            .addCase(loadRegistrationDetails.fulfilled, (state, { payload, meta }) => {
                // none for a date closed since: opening another or the list forgets the request
                if (meta.requestId === state.detailsRequest) {
                    Object.assign(state, { loadingDetails: false, details: payload });
                }
            })
            .addCase(loadRegistrationDetails.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.detailsRequest) {
                    Object.assign(state, { loadingDetails: false, error: payload });
                }
            })
            .addCase(removeRegistration.fulfilled, (state, { payload }) => {
                state.message = { key: 'registrations.removed', values: payload };
                state.error = null;
            })
            .addCase(removeRegistration.rejected, (state, { payload }) => {
                state.error = payload;
            });
    },
});

export const { registrationsOpened } = registrationsSlice.actions;
export default registrationsSlice.reducer;
