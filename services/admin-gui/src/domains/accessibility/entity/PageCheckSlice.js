import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { ignoreWordBeforePublishing, runAiCheck } from '../control/PageCheckRequests.js';
import { withoutWord } from './AccessibilityModel.js';

/**
 * The checks of a page in the editor: the hints before publishing (hints: [{ view, hints }], error: errorInfo when a word could not be ignored) and the AI check (ai: step
 * ask | running | done, its hints by view, error: errorInfo, request: the check of the open dialog — an answer for the one closed before does not count). Each dialog starts its own afresh.
 */
const initialState = { hints: [], error: null, ai: { step: 'ask', groups: [], error: null, request: null } };

const pageCheckSlice = createSlice({
    name: 'pageCheck',
    initialState,
    reducers: {
        publishCheckOpened: (state, { payload: hints }) => {
            Object.assign(state, { hints, error: null });
        },
        aiCheckOpened: (state) => {
            state.ai = initialState.ai;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(ignoreWordBeforePublishing.pending, (state) => {
                state.error = null;
            })
            .addCase(ignoreWordBeforePublishing.rejected, (state, { payload }) => {
                state.error = payload;
            })
            .addCase(ignoreWordBeforePublishing.fulfilled, (state, { payload: { hint, view } }) => {
                state.hints = withoutWord(state.hints, hint, view);
            })
            .addCase(runAiCheck.pending, (state, { meta }) => {
                Object.assign(state.ai, { step: 'running', error: null, request: meta.requestId });
            })
            .addCase(runAiCheck.fulfilled, (state, { payload: groups, meta }) => {
                if (meta.requestId === state.ai.request) {
                    Object.assign(state.ai, { step: 'done', groups });
                }
            })
            .addCase(runAiCheck.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.ai.request) {
                    Object.assign(state.ai, { step: 'ask', error: payload });
                }
            });
    },
});

export const { publishCheckOpened, aiCheckOpened } = pageCheckSlice.actions;
export default pageCheckSlice.reducer;
