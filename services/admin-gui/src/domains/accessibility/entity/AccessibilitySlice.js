import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { askAiStatus, checkSite, ignoreWord, makeSignLanguagePage, openSignLanguage, openWords, saveWordsOf }
    from '../control/AccessibilityRequests.js';
import { wordsDraft } from './AccessibilityModel.js';

/**
 * The accessibility page: the pages with their hints, whether the AI can be asked, the own words per language (as
 * saved, and as typed: wordDrafts), the page in sign language. message { key, values } of the page and of the words
 * card each; errors: errorInfo, one per card.
 */
const initialState = {
    checking: true, pages: [], error: null, message: null, ai: { enabled: false },
    words: { loading: true, languages: [], saving: null, message: null, error: null }, wordDrafts: {},
    signLanguage: { loading: true, pageId: null, making: false, error: null },
};

const accessibilitySlice = createSlice({
    name: 'accessibility',
    initialState,
    reducers: {
        /** One of the two text fields of a list typed (part: add or ignore). */
        wordsTyped: (state, { payload: { language, kind, part, text } }) => {
            state.wordDrafts[language][kind][part] = text;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(checkSite.pending, (state) => {
                state.checking = true;
                state.error = null;
            })
            .addCase(checkSite.fulfilled, (state, { payload: pages }) => {
                state.checking = false;
                state.pages = pages;
            })
            .addCase(checkSite.rejected, (state, { payload }) => {
                state.checking = false;
                state.error = payload;
            })
            .addCase(askAiStatus.fulfilled, (state, { payload: ai }) => {
                state.ai = ai;
            })
            .addCase(ignoreWord.fulfilled, (state, { meta }) => {
                state.message = { key: 'accessibility.wordIgnored', values: { word: meta.arg.hint.values.word } };
            })
            .addCase(ignoreWord.rejected, (state, { payload }) => {
                state.error = payload;
            })
            .addCase(openWords.fulfilled, (state, { payload: languages }) => {
                Object.assign(state.words, { loading: false, languages });
                state.wordDrafts = Object.fromEntries(languages.map(words => [words.language, wordsDraft(words)]));
            })
            .addCase(openWords.rejected, (state, { payload }) => {
                Object.assign(state.words, { loading: false, error: payload });
            })
            .addCase(saveWordsOf.pending, (state, { meta }) => {
                Object.assign(state.words, { saving: meta.arg, message: null, error: null });
            })
            .addCase(saveWordsOf.fulfilled, (state, { payload: saved }) => {
                const words = state.words;
                words.saving = null;
                words.languages = words.languages.map(found => (found.language === saved.language ? saved : found));
                state.wordDrafts[saved.language] = wordsDraft(saved);
                words.message = { key: 'accessibility.words.saved', values: { language: saved.language } };
            })
            .addCase(saveWordsOf.rejected, (state, { payload }) => {
                Object.assign(state.words, { saving: null, error: payload });
            })
            .addCase(openSignLanguage.fulfilled, (state, { payload: pageId }) => {
                Object.assign(state.signLanguage, { loading: false, pageId });
            })
            .addCase(openSignLanguage.rejected, (state, { payload }) => {
                Object.assign(state.signLanguage, { loading: false, error: payload });
            })
            .addCase(makeSignLanguagePage.pending, (state) => {
                Object.assign(state.signLanguage, { making: true, error: null });
            })
            .addCase(makeSignLanguagePage.fulfilled, (state, { payload: pageId }) => {
                Object.assign(state.signLanguage, { making: false, pageId });
            })
            .addCase(makeSignLanguagePage.rejected, (state, { payload }) => {
                Object.assign(state.signLanguage, { making: false, error: payload });
            });
    },
});

export const { wordsTyped } = accessibilitySlice.actions;
export default accessibilitySlice.reducer;
