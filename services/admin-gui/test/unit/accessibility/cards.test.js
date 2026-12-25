import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { fullBlocked, ignoreKind, languageOfView, lines, statementDraft, withHints, wordsDraft, wordsToSave }
    from '../../../src/domains/accessibility/entity/AccessibilityModel.js';
import { aiDraft, aiToSave, withProvider } from '../../../src/domains/accessibility/entity/AiPresets.js';
import { wordsTyped } from '../../../src/domains/accessibility/entity/AccessibilitySlice.js';
import statementReducer, { barrierAdded, barrierChanged, barrierRemoved } from '../../../src/domains/accessibility/entity/StatementSlice.js';
import aiReducer, { keyTyped, providerChosen } from '../../../src/domains/accessibility/entity/AiSettingsSlice.js';
import { checkSite, ignoreWord, openAiSettings, openStatement, openWords, saveAiDraft, saveWordsOf }
    from '../../../src/domains/accessibility/control/AccessibilityRequests.js';

const WORDS_DE = { language: 'de', vagueLinks: { defaults: ['hier'], add: ['mehr'], ignore: [] }, emptyAlts: { defaults: ['Bild'], add: [], ignore: ['Foto'] } };
const HINT = { rule: 'linkVague', blockId: 'b1', values: { word: 'hier' } };

describe('AccessibilityModel', () => {
    it('countsTheHintsOfThePagesWithHints', () => {
        const pages = [{ hints: [HINT, HINT] }, { hints: [] }, { hints: [HINT] }];
        expect(withHints(pages)).toEqual({ pages: [pages[0], pages[2]], hints: pages[0].hints.length + pages[2].hints.length });
    });

    it('namesTheListOfAWordAsTheServerDoes', () => {
        expect(ignoreKind({ rule: 'altMeaningless' })).toBe('EMPTY_ALTS');
        expect(ignoreKind(HINT)).toBe('VAGUE_LINKS');
        expect(languageOfView('de-x-easy')).toBe('de');
    });

    it('turnsTheTextFieldsIntoWordsAndBack', () => {
        expect(lines(' mehr \n\n weiter\n')).toEqual(['mehr', 'weiter']);
        const draft = wordsDraft(WORDS_DE);
        expect(draft).toEqual({ vagueLinks: { add: 'mehr', ignore: '' }, emptyAlts: { add: '', ignore: 'Foto' } });
        expect(wordsToSave('de', { ...draft, vagueLinks: { add: 'mehr\nweiter', ignore: '' } }))
            .toEqual({ language: 'de', vagueLinks: { add: ['mehr', 'weiter'], ignore: [] }, emptyAlts: { add: [], ignore: ['Foto'] } });
    });

    it('startsAStatementWithTheWebsitesNameAndBlocksFullWhileBarriersAreKnown', () => {
        expect(statementDraft(null, 'Praxis')).toMatchObject({ organisation: 'Praxis', status: 'PARTIAL', barriers: [] });
        expect(fullBlocked([], [])).toBe(false);
        expect(fullBlocked([{ title: 'x' }], [])).toBe(true);
    });

    it('keepsTheStoredKeyUnlessOneIsTypedOrRemoved', () => {
        const draft = aiDraft({ enabled: true, provider: 'custom', url: null, model: null });
        expect(draft).toMatchObject({ url: '', model: '' });
        expect(withProvider(draft, 'mistral')).toMatchObject({ provider: 'mistral', url: 'https://api.mistral.ai/v1' });
        expect(aiToSave(draft, '', false).apiKey).toBeNull();
        expect(aiToSave(draft, 'sk-1', false).apiKey).toBe('sk-1');
        expect(aiToSave(draft, 'sk-1', true).apiKey).toBe('');
    });
});

describe('StatementSlice and AiSettingsSlice', () => {
    it('changesTheBarriersOfTheDraft', () => {
        let state = statementReducer(undefined, openStatement.fulfilled({ statement: null, automatic: [], siteName: 'Praxis' }, 'o1'));
        state = statementReducer(state, barrierAdded());
        state = statementReducer(state, barrierChanged({ index: 0, changes: { title: 'Videos ohne Untertitel' } }));
        expect(state.draft.barriers).toEqual([{ title: 'Videos ohne Untertitel', description: '', measure: '', schedule: '', alternative: '' }]);
        expect(statementReducer(state, barrierRemoved(0)).draft.barriers).toEqual([]);
    });

    it('emptiesTheTypedKeyAfterSaving', () => {
        let state = aiReducer(undefined, openAiSettings.fulfilled({ enabled: false, provider: 'custom', url: null, model: null, hasKey: false }, 'o1'));
        state = aiReducer(state, providerChosen('ollama'));
        state = aiReducer(state, keyTyped('sk-1'));
        expect(state).toMatchObject({ apiKey: 'sk-1', saved: false, draft: { provider: 'ollama' } });
        state = aiReducer(state, saveAiDraft.fulfilled({ enabled: false, provider: 'ollama', url: 'u', model: 'm', hasKey: true }, 's1', false));
        expect(state).toMatchObject({ apiKey: '', saved: true, draft: { hasKey: true } });
    });
});

describe('AccessibilityRequests', () => {
    beforeEach(() => {
        apiGet.mockReset();
        post.mockReset();
        put.mockReset();
    });

    it('savesTheTypedWordsAndChecksThePagesAgain', async () => {
        apiGet.mockImplementation(async (url) => ({ data: url.endsWith('/words') ? [WORDS_DE] : [] }));
        await store.dispatch(openWords());
        store.dispatch(wordsTyped({ language: 'de', kind: 'vagueLinks', part: 'add', text: 'mehr\nweiter' }));
        put.mockResolvedValue({ data: { ...WORDS_DE, vagueLinks: { ...WORDS_DE.vagueLinks, add: ['mehr', 'weiter'] } } });
        await store.dispatch(saveWordsOf('de'));
        expect(put).toHaveBeenCalledWith('/api/admin/accessibility/words', expect.objectContaining({ vagueLinks: { add: ['mehr', 'weiter'], ignore: [] } }));
        expect(apiGet).toHaveBeenCalledWith('/api/admin/accessibility');
        expect(store.getState().accessibility.words.message).toEqual({ key: 'accessibility.words.saved', values: { language: 'de' } });
    });

    it('ignoresAWordFromAHintAndSaysWhich', async () => {
        apiGet.mockImplementation(async (url) => ({ data: url.endsWith('/words') ? [WORDS_DE] : [] }));
        post.mockResolvedValue({ data: WORDS_DE });
        await store.dispatch(ignoreWord({ hint: HINT, view: 'de-x-easy' }));
        expect(post).toHaveBeenCalledWith('/api/admin/accessibility/words/de/ignore', { kind: 'VAGUE_LINKS', word: 'hier' });
        expect(store.getState().accessibility.message).toEqual({ key: 'accessibility.wordIgnored', values: { word: 'hier' } });
    });

    describe('own words typed but not saved', () => {
        const drafts = () => store.getState().accessibility.wordDrafts.de;
        const typed = (kind, part, text) => store.dispatch(wordsTyped({ language: 'de', kind, part, text }));
        const IGNORED = { ...WORDS_DE, vagueLinks: { ...WORDS_DE.vagueLinks, ignore: ['hier'] } };

        beforeEach(async () => {
            apiGet.mockImplementation(async (url) => ({ data: url.endsWith('/words') ? [WORDS_DE] : [] }));
            await store.dispatch(openWords());
        });

        it('stayWhenAWordOfAHintIsIgnored', async () => {
            typed('vagueLinks', 'add', 'mehr\nweiter');
            typed('vagueLinks', 'ignore', 'dort');
            typed('emptyAlts', 'add', 'Foto 1');
            post.mockResolvedValue({ data: IGNORED });
            await store.dispatch(ignoreWord({ hint: HINT, view: 'de' }));
            expect(drafts()).toEqual({ vagueLinks: { add: 'mehr\nweiter', ignore: 'dort\nhier' }, emptyAlts: { add: 'Foto 1', ignore: 'Foto' } });
        });

        it('areAsSavedWhenNothingWasTypedAndNeverTwice', async () => {
            post.mockResolvedValue({ data: IGNORED });
            await store.dispatch(ignoreWord({ hint: HINT, view: 'de' }));
            expect(drafts()).toEqual(wordsDraft(IGNORED));
            expect(store.getState().accessibility.words.languages).toEqual([IGNORED]);

            await store.dispatch(openWords());
            typed('vagueLinks', 'ignore', 'hier\n');
            await store.dispatch(ignoreWord({ hint: HINT, view: 'de' }));
            expect(drafts().vagueLinks.ignore).toBe('hier\n');
        });

        it('stayWhenTypedWhileTheOthersAreBeingSaved', async () => {
            typed('vagueLinks', 'add', 'mehr\nweiter');
            const saved = { ...WORDS_DE, vagueLinks: { ...WORDS_DE.vagueLinks, add: ['mehr', 'weiter'] } };
            put.mockResolvedValue({ data: saved });
            const saving = store.dispatch(saveWordsOf('de'));
            typed('vagueLinks', 'add', 'mehr\nweiter\nklick');
            await saving;
            expect(drafts().vagueLinks.add).toBe('mehr\nweiter\nklick');

            await store.dispatch(saveWordsOf('de'));
            expect(drafts()).toEqual(wordsDraft(saved));
        });
    });

    it('showsTheLoadErrorWhenTheCheckFails', async () => {
        apiGet.mockRejectedValue(new Error('down'));
        await store.dispatch(checkSite());
        expect(store.getState().accessibility).toMatchObject({ checking: false, error: { fallbackKey: 'errors.load' } });
    });
});
