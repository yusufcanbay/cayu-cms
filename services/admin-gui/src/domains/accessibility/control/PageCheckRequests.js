import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { ignoreHintWord } from './AccessibilityControl.js';
import { checkWithAi } from './AiControl.js';

// own file next to the controls: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** A word not reported on this website any more, from the hints before publishing (the dialog takes its hints away). */
export const ignoreWordBeforePublishing = createAsyncThunk('pageCheck/ignore', async ({ hint, view }, { rejectWithValue }) => {
    try {
        await ignoreHintWord(hint, view);
        return { hint, view };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The AI's view of each view of a page: its hints by view. */
export const runAiCheck = createAsyncThunk('pageCheck/ai', async ({ pageId, views }, { rejectWithValue }) => {
    try {
        const answers = await Promise.all(views.map(view => checkWithAi(pageId, view)));
        return views.map((view, index) => ({ view, hints: answers[index].hints }));
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'accessibility.ai.failed'));
    }
});
