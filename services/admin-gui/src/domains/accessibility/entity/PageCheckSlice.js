import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { ignoreWordBeforePublishing, runAiCheck } from '../control/PageCheckRequests.js';
import { withoutWord } from './AccessibilityModel.js';

/**
 * The checks of a page in the editor: the hints before publishing (hints: [{ view, hints }]) and the AI check (ai: step
 * ask | running | done, its hints by view, error: errorInfo). Each dialog starts its own afresh.
 */
const initialState = { hints: [], ai: { step: 'ask', groups: [], error: null } };

const pageCheckSlice = createSlice({
    name: 'pageCheck',
    initialState,
    reducers: {
        publishCheckOpened: (state, { payload: hints }) => {
            state.hints = hints;
        },
        aiCheckOpened: (state) => {
            state.ai = initialState.ai;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(ignoreWordBeforePublishing.fulfilled, (state, { payload: { hint, view } }) => {
                state.hints = withoutWord(state.hints, hint, view);
            })
            .addCase(runAiCheck.pending, (state) => {
                Object.assign(state.ai, { step: 'running', error: null });
            })
            .addCase(runAiCheck.fulfilled, (state, { payload: groups }) => {
                Object.assign(state.ai, { step: 'done', groups });
            })
            .addCase(runAiCheck.rejected, (state, { payload }) => {
                Object.assign(state.ai, { step: 'ask', error: payload });
            });
    },
});

export const { publishCheckOpened, aiCheckOpened } = pageCheckSlice.actions;
export default pageCheckSlice.reducer;
