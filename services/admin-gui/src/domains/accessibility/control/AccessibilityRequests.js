import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadSite } from '../../settings/control/SettingsControl.js';
import { wordsToSave } from '../entity/AccessibilityModel.js';
import { aiToSave } from '../entity/AiPresets.js';
import { ignoreHintWord, loadSignLanguage, loadSiteHints, loadStatement, loadWords, makeSignLanguage, saveStatement, saveWords }
    from './AccessibilityControl.js';
import { loadAiSettings, loadAiStatus, saveAiSettings } from './AiControl.js';

// own file next to the controls: the slices need these for their extraReducers (one file would be a cycle, like audit)

const LOAD = 'errors.load';

/** Every page in every view, checked as the website shows it — on opening and on request. */
export const checkSite = createAsyncThunk('accessibility/check', async (_, { rejectWithValue }) => {
    try {
        return await loadSiteHints();
    } catch (err) {
        return rejectWithValue(errorInfo(err, LOAD));
    }
});

/** Whether the AI check can be asked (off when it cannot be asked: loadAiStatus never fails). */
export const askAiStatus = createAsyncThunk('accessibility/aiStatus', () => loadAiStatus());

export const openWords = createAsyncThunk('accessibility/words', async (_, { rejectWithValue }) => {
    try {
        return await loadWords();
    } catch (err) {
        return rejectWithValue(errorInfo(err, LOAD));
    }
});

/** The words of one language saved: the pages are checked again with them. */
export const saveWordsOf = createAsyncThunk('accessibility/saveWords', async (language, { getState, dispatch, rejectWithValue }) => {
    try {
        const saved = await saveWords(wordsToSave(language, getState().accessibility.wordDrafts[language]));
        dispatch(checkSite());
        return saved;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** A word not reported on this website any more, straight from a hint: the pages checked again; its answer: the own words of that language. */
export const ignoreWord = createAsyncThunk('accessibility/ignore', async ({ hint, view }, { dispatch, rejectWithValue }) => {
    try {
        const saved = await ignoreHintWord(hint, view);
        dispatch(checkSite());
        return saved;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const openSignLanguage = createAsyncThunk('accessibility/signLanguage', async (_, { rejectWithValue }) => {
    try {
        return (await loadSignLanguage()).pageId;
    } catch (err) {
        return rejectWithValue(errorInfo(err, LOAD));
    }
});

/** The page in sign language made from its template (or the one made before). */
export const makeSignLanguagePage = createAsyncThunk('accessibility/makeSignLanguage', async (_, { rejectWithValue }) => {
    try {
        return (await makeSignLanguage()).pageId;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The statement as saved and the barriers found now, with the website's name (the organisation of a new statement). */
export const openStatement = createAsyncThunk('statement/open', async (_, { rejectWithValue }) => {
    try {
        const [{ statement, automatic }, site] = await Promise.all([loadStatement(), loadSite()]);
        return { statement, automatic, siteName: site.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err, LOAD));
    }
});

/** Saved: its page made (as a draft) or brought up to date. */
export const saveStatementDraft = createAsyncThunk('statement/save', async (_, { getState, rejectWithValue }) => {
    try {
        return await saveStatement(getState().statement.draft);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const openAiSettings = createAsyncThunk('aiSettings/open', async (_, { rejectWithValue }) => {
    try {
        return await loadAiSettings();
    } catch (err) {
        return rejectWithValue(errorInfo(err, LOAD));
    }
});

/** removeKey: the stored key goes; else a key typed replaces it, none typed keeps it. */
export const saveAiDraft = createAsyncThunk('aiSettings/save', async (removeKey, { getState, rejectWithValue }) => {
    const { draft, apiKey } = getState().aiSettings;
    try {
        return await saveAiSettings(aiToSave(draft, apiKey, removeKey));
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
