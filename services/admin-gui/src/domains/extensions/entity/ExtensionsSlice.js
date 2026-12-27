import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadExtensions } from '../control/ExtensionRequests.js';

/** Other programs next to CaYu (docker/extensions/): their entries in the side bar, { name, href } — the server says which, CaYu knows none. */
const extensionsSlice = createSlice({
    name: 'extensions',
    initialState: { list: [] },
    reducers: {},
    extraReducers: (builder) => {
        builder
            // a late answer cannot be: asked for once, when the admin opens
            .addCase(loadExtensions.fulfilled, (state, { payload }) => {
                state.list = payload;
            })
            // not loaded: no entries — the side bar works on without them
            .addCase(loadExtensions.rejected, (state) => {
                state.list = [];
            });
    },
});

export default extensionsSlice.reducer;
