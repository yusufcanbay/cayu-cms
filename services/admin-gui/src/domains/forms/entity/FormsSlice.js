import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { createContactForm, openForms } from '../control/FormsRequests.js';

/** The forms by id, in the order the server sends them. */
const formsAdapter = createEntityAdapter();

/** The list of forms: spam held off per form id (blocked), error: errorInfo. */
const initialState = formsAdapter.getInitialState({ loading: true, blocked: {}, error: null });

const formsSlice = createSlice({
    name: 'forms',
    initialState,
    reducers: {},
    extraReducers: (builder) => {
        builder
            .addCase(openForms.pending, () => initialState)
            .addCase(openForms.fulfilled, (state, { payload: { forms, blocked } }) => {
                state.loading = false;
                state.blocked = blocked;
                formsAdapter.setAll(state, forms);
            })
            .addCase(openForms.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(createContactForm.pending, (state) => {
                state.error = null;
            })
            .addCase(createContactForm.rejected, (state, { payload }) => {
                state.error = payload;
            });
    },
});

/** The forms as a list (the store keeps them by id). */
export const { selectAll: selectForms } = formsAdapter.getSelectors();

export default formsSlice.reducer;
