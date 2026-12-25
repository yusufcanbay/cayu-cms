import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { checkVersion, requestUpdate } from '../control/VersionRequests.js';

/** The card "Version": what the server wrote (UpdateDto); asking = "update now" on its way. error: errorInfo. */
const versionSlice = createSlice({
    name: 'version',
    initialState: { loading: true, asking: false, version: null, error: null, request: null },
    reducers: {},
    extraReducers: (builder) => {
        builder
            .addCase(checkVersion.pending, (state, { meta }) => {
                Object.assign(state, { request: meta.requestId, error: null });
            })
            .addCase(checkVersion.fulfilled, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { loading: false, version: payload });
                }
            })
            .addCase(checkVersion.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { loading: false, error: payload });
                }
            })
            .addCase(requestUpdate.pending, (state) => {
                Object.assign(state, { asking: true, error: null });
            })
            .addCase(requestUpdate.fulfilled, (state, { payload }) => {
                Object.assign(state, { asking: false, version: payload });
            })
            .addCase(requestUpdate.rejected, (state, { payload }) => {
                Object.assign(state, { asking: false, error: payload });
            });
    },
});

export default versionSlice.reducer;
