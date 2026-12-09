import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadRegistrationDetails, loadRegistrations, removeRegistration } from '../control/RegistrationsRequests.js';

/**
 * The registrations for dates (ticket #31): the dates with registration (list) and, when one is opened, its people (details: { event, registrations }).
 * message { key, values }, error: errorInfo.
 */
const initialState = { loading: true, list: [], openId: null, details: null, loadingDetails: false, message: null, error: null };

const registrationsSlice = createSlice({
    name: 'registrations',
    initialState,
    reducers: {
        /** The people of a date shown (its id) — or (null) back to the list of dates. */
        registrationsOpened: (state, { payload: eventId }) => {
            state.openId = eventId;
            state.details = null;
            state.message = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadRegistrations.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.list = payload;
                state.error = null;
            })
            .addCase(loadRegistrations.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(loadRegistrationDetails.pending, (state) => {
                state.loadingDetails = true;
            })
            .addCase(loadRegistrationDetails.fulfilled, (state, { payload }) => {
                state.loadingDetails = false;
                // only the answer for the date still open counts
                if (payload.event.eventId === state.openId) {
                    state.details = payload;
                }
            })
            .addCase(loadRegistrationDetails.rejected, (state, { payload }) => {
                state.loadingDetails = false;
                state.error = payload;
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
