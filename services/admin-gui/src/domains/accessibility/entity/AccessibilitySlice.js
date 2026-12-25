import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { askAiStatus, checkSite, ignoreWord, makeSignLanguagePage, openSignLanguage, openWords, saveWordsOf }
    from '../control/AccessibilityRequests.js';
import { draftWithNewWords, wordsDraft } from './AccessibilityModel.js';

/**
 * The accessibility page: the pages with their hints, request: the check asked for last — only its answer counts, whether the AI can be asked, the own words per language (as
 * saved, and as typed: wordDrafts; typedWords: the languages typed in since they were last sent), the page in sign
 * language. message { key, values } of the page and of the words card each; errors: errorInfo, one per card.
 */
const initialState = {
    checking: true, request: null, pages: [], error: null, message: null, ai: { enabled: false },
    words: { loading: true, languages: [], saving: null, message: null, error: null }, wordDrafts: {}, typedWords: {},
    signLanguage: { loading: true, pageId: null, making: false, error: null },
};

/** The words of all languages with those of one as saved now. */
const withSaved = (languages, saved) => languages.map(words => (words.language === saved.language ? saved : words));

const accessibilitySlice = createSlice({
    name: 'accessibility',
    initialState,
    reducers: {
        /** One of the two text fields of a list typed (part: add or ignore). */
        wordsTyped: (state, { payload: { language, kind, part, text } }) => {
            state.wordDrafts[language][kind][part] = text;
            state.typedWords[language] = true;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(checkSite.pending, (state, { meta }) => {
                Object.assign(state, { checking: true, request: meta.requestId, message: null, error: null });
            })
            .addCase(checkSite.fulfilled, (state, { payload: pages, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { checking: false, pages });
                }
            })
            .addCase(checkSite.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { checking: false, error: payload });
                }
            })
            .addCase(askAiStatus.fulfilled, (state, { payload: ai }) => {
                state.ai = ai;
            })
            .addCase(ignoreWord.fulfilled, (state, { payload: saved, meta }) => {
                const before = state.words.languages.find(words => words.language === saved.language);
                // the card of the words may not be loaded yet: then it comes with the new word
                if (before) {
                    state.wordDrafts[saved.language] = draftWithNewWords(state.wordDrafts[saved.language], before, saved);
                    state.words.languages = withSaved(state.words.languages, saved);
                }
                state.message = { key: 'accessibility.wordIgnored', values: { word: meta.arg.hint.values.word } };
            })
            .addCase(ignoreWord.rejected, (state, { payload }) => {
                state.error = payload;
            })
            .addCase(openWords.pending, (state) => {
                Object.assign(state.words, { loading: true, message: null, error: null });
            })
            .addCase(openWords.fulfilled, (state, { payload: languages }) => {
                Object.assign(state.words, { loading: false, languages });
                state.typedWords = {};
                state.wordDrafts = Object.fromEntries(languages.map(words => [words.language, wordsDraft(words)]));
            })
            .addCase(openWords.rejected, (state, { payload }) => {
                Object.assign(state.words, { loading: false, error: payload });
            })
            .addCase(saveWordsOf.pending, (state, { meta }) => {
                Object.assign(state.words, { saving: meta.arg, message: null, error: null });
                state.typedWords[meta.arg] = false;
            })
            .addCase(saveWordsOf.fulfilled, (state, { payload: saved }) => {
                const words = state.words;
                words.saving = null;
                words.languages = withSaved(words.languages, saved);
                // typed while it was saved: stays, to be saved next
                if (!state.typedWords[saved.language]) {
                    state.wordDrafts[saved.language] = wordsDraft(saved);
                }
                words.message = { key: 'accessibility.words.saved', values: { language: saved.language } };
            })
            .addCase(saveWordsOf.rejected, (state, { payload }) => {
                Object.assign(state.words, { saving: null, error: payload });
            })
            .addCase(openSignLanguage.pending, (state) => {
                Object.assign(state.signLanguage, { loading: true, error: null });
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
