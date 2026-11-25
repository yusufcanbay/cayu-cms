import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { runWordPressImport, takeOldColor } from '../control/SiteTemplateRequests.js';

/** The WordPress import: running, the report when done, the old colour taken (or being taken), error: errorInfo. */
const initialState = { running: false, report: null, colorTaken: false, takingColor: false, error: null };

const wordPressImportSlice = createSlice({
    name: 'wordPressImport',
    initialState,
    reducers: {
        /** The dialog opened: a new import. */
        wordPressImportOpened: () => initialState,
        /** Another file chosen: the error about the last one goes. */
        importFileChosen: (state) => {
            state.error = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(runWordPressImport.pending, (state) => {
                Object.assign(state, { running: true, error: null });
            })
            .addCase(runWordPressImport.fulfilled, (state, { payload }) => {
                Object.assign(state, { running: false, report: payload });
            })
            .addCase(runWordPressImport.rejected, (state, { payload }) => {
                Object.assign(state, { running: false, error: payload });
            })
            .addCase(takeOldColor.pending, (state) => {
                Object.assign(state, { takingColor: true, error: null });
            })
            .addCase(takeOldColor.fulfilled, (state) => {
                Object.assign(state, { takingColor: false, colorTaken: true });
            })
            .addCase(takeOldColor.rejected, (state, { payload }) => {
                Object.assign(state, { takingColor: false, error: payload });
            });
    },
});

export const { wordPressImportOpened, importFileChosen } = wordPressImportSlice.actions;
export default wordPressImportSlice.reducer;
