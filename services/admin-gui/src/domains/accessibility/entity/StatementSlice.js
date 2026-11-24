import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openStatement, saveStatementDraft } from '../control/AccessibilityRequests.js';
import { emptyBarrier, statementDraft } from './AccessibilityModel.js';

/** The statement card: the draft, the barriers CaYu found, written: the page just made or updated (its id), error: errorInfo. */
const initialState = { loading: true, draft: null, automatic: [], saving: false, written: null, error: null };

const statementSlice = createSlice({
    name: 'statement',
    initialState,
    reducers: {
        /** Organisation, status, contact person, phone or email. */
        statementChanged: (state, { payload }) => {
            Object.assign(state.draft, payload);
        },
        barrierChanged: (state, { payload: { index, changes } }) => {
            Object.assign(state.draft.barriers[index], changes);
        },
        barrierAdded: (state) => {
            state.draft.barriers.push(emptyBarrier());
        },
        barrierRemoved: (state, { payload: index }) => {
            state.draft.barriers.splice(index, 1);
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openStatement.pending, () => initialState)
            .addCase(openStatement.fulfilled, (state, { payload: { statement, automatic, siteName } }) => {
                Object.assign(state, { loading: false, draft: statementDraft(statement, siteName), automatic });
            })
            .addCase(openStatement.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            .addCase(saveStatementDraft.pending, (state) => {
                Object.assign(state, { saving: true, error: null, written: null });
            })
            .addCase(saveStatementDraft.fulfilled, (state, { payload: { statement, automatic } }) => {
                Object.assign(state, { saving: false, draft: statementDraft(statement, null), automatic, written: statement.pageId });
            })
            .addCase(saveStatementDraft.rejected, (state, { payload }) => {
                Object.assign(state, { saving: false, error: payload });
            });
    },
});

export const { statementChanged, barrierChanged, barrierAdded, barrierRemoved } = statementSlice.actions;
export default statementSlice.reducer;
