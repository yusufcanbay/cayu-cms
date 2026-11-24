import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { checkHealth } from '../control/HealthRequests.js';

/** The card "Zustand des Servers": the last answer stays while checking again. error: errorInfo. */
const healthSlice = createSlice({
    name: 'health',
    initialState: { loading: true, checking: false, health: null, error: null, request: null },
    reducers: {},
    extraReducers: (builder) => {
        builder
            .addCase(checkHealth.pending, (state, { meta }) => {
                state.checking = true;
                state.request = meta.requestId;
            })
            .addCase(checkHealth.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { loading: false, checking: false, health: payload, error: null });
                }
            })
            .addCase(checkHealth.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { loading: false, checking: false, error: payload });
                }
            });
    },
});

export default healthSlice.reducer;
