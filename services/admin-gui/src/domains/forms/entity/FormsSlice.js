import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { createContactForm, openForms } from '../control/FormsRequests.js';

/** The forms by id, in the order the server sends them. */
const formsAdapter = createEntityAdapter();

/** The list of forms: spam held off per form id (blocked), creating: a new one is made or about to open, error: errorInfo. */
const initialState = formsAdapter.getInitialState({ loading: true, blocked: {}, creating: false, error: null });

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
            // stays on when the form is there: its page opens, a second click in between must not make another one
            .addCase(createContactForm.pending, (state) => {
                state.creating = true;
                state.error = null;
            })
            .addCase(createContactForm.rejected, (state, { payload }) => {
                state.creating = false;
                state.error = payload;
            });
    },
});

/** The forms as a list (the store keeps them by id). */
export const { selectAll: selectForms } = formsAdapter.getSelectors();

export default formsSlice.reducer;
