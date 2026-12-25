import { describe, expect, it } from 'vitest';
import reducer, { CHECK, cssCheckCleared, cssCheckFailed, cssCheckFinished, cssCheckStarted, cssDiscarded, cssPreviewed, cssSwitchToggled, cssTyped, errorLine, isDirty }
    from '../../../src/domains/design/entity/CustomCssSlice.js';
import { newProblems } from '../../../src/shared/utils/axeProblems.js';
import siteCheck, { CSS_SITE_CHECK, cssPageChecked, cssSiteCheckFailed, cssSiteCheckFinished, cssSiteCheckStarted, problemCount }
    from '../../../src/domains/accessibility/entity/CssSiteCheckSlice.js';
import { openCustomCss, saveCustomCss } from '../../../src/domains/design/control/CustomCssRequests.js';

const SAVED = { css: 'a { color: red; }', active: true };
const SITE = { defaultLanguage: 'de' };
const PAGE = { id: 'p1', translations: { de: { slug: '' } } };

function opened() {
    return reducer(undefined, openCustomCss.fulfilled({ saved: SAVED, site: SITE, homeId: 'p1', pages: [PAGE] }, 'r1'));
}

describe('CustomCssSlice', () => {
    it('keepsWhatIsTypedWhileTheCssIsBeingSaved', () => {
        const typed = 'a { color: blue; }';
        const sent = { css: typed, active: true };
        const saving = reducer(reducer(opened(), cssTyped(typed)), saveCustomCss.pending('s1'));
        expect(reducer(saving, saveCustomCss.fulfilled(sent, 's1')).draft).toEqual(sent);

        const typedOn = reducer(reducer(saving, cssTyped(`${typed} b { margin: 0; }`)), saveCustomCss.fulfilled(sent, 's1'));
        expect(typedOn).toMatchObject({ saving: false, saved: sent, draft: { css: `${typed} b { margin: 0; }` } });
        expect(isDirty(typedOn)).toBe(true);

        const switchedOff = reducer(reducer(saving, cssSwitchToggled(false)), saveCustomCss.fulfilled(sent, 's1'));
        expect(switchedOff.draft.active).toBe(false);
    });

    it('opened: the draft and the preview show what is saved, on the start page', () => {
        const state = opened();
        expect(state.draft).toEqual(SAVED);
        expect(state.shown).toBe(SAVED.css);
        expect(state.preview).toEqual({ pageId: 'p1', view: 'de' });
        expect(isDirty(state)).toBe(false);
    });

    it('typing changes the draft, the preview only when asked for', () => {
        const typed = reducer(opened(), cssTyped('b {}'));
        expect(isDirty(typed)).toBe(true);
        expect(typed.shown).toBe(SAVED.css);
        expect(reducer(typed, cssPreviewed()).shown).toBe('b {}');
    });

    it('the switch alone is a change too; discarding goes back to what is saved', () => {
        const switched = reducer(opened(), cssSwitchToggled(false));
        expect(isDirty(switched)).toBe(true);
        const typed = reducer(reducer(switched, cssTyped('b {}')), cssPreviewed());
        const back = reducer(typed, cssDiscarded());
        expect(back.draft).toEqual(SAVED);
        expect(back.shown).toBe(SAVED.css);
        expect(isDirty(back)).toBe(false);
    });

    it('saved: the answer of the server is the new saved state, with what it says', () => {
        const off = { css: 'b {}', active: false };
        const saving = reducer(reducer(opened(), cssTyped('b {}\r\n')), saveCustomCss.pending('r2'));
        const state = reducer(saving, saveCustomCss.fulfilled(off, 'r2'));
        expect(state.saved).toEqual(off);
        expect(isDirty(state)).toBe(false);
        expect(state.message).toBe('design.css.savedOff');
        expect(reducer(opened(), saveCustomCss.fulfilled(SAVED, 'r3')).message).toBe('design.css.savedOn');
    });

    it('errorLine: the line an error names, nothing for errors without one', () => {
        expect(errorLine({ code: 'customCss.forbidden', details: { line: '3', word: 'url(' } })).toBe(3);
        expect(errorLine({ code: 'customCss.tooLarge', details: { line: '0' } })).toBeNull();
        expect(errorLine({ code: 'errors.generic' })).toBeNull();
        expect(errorLine(null)).toBeNull();
    });
});

describe('newProblems', () => {
    const node = (target, contrast) => ({ target: [target], any: contrast ? [{ data: contrast }] : [] });
    const header = node('.cayu-header', { contrastRatio: 2.84, expectedContrastRatio: '4.5:1' });

    it('only places the CSS adds, each with its rule, words and contrast', () => {
        const before = [{ id: 'region', help: 'Inhalt in Landmarks', nodes: [node('.alt')] }];
        const after = [
            { id: 'region', help: 'Inhalt in Landmarks', nodes: [node('.alt')] },
            { id: 'color-contrast', help: 'Kontrast reicht nicht', nodes: [header, node('.cayu-footer', { contrastRatio: 3.1, expectedContrastRatio: '4.5:1' })] },
        ];
        expect(newProblems(before, after)).toEqual([
            { rule: 'color-contrast', help: 'Kontrast reicht nicht', target: '.cayu-header', contrast: { ratio: 2.84, expected: 4.5 } },
            { rule: 'color-contrast', help: 'Kontrast reicht nicht', target: '.cayu-footer', contrast: { ratio: 3.1, expected: 4.5 } },
        ]);
    });

    it('the same place under another rule is new; one already there is not', () => {
        const before = [{ id: 'color-contrast', help: 'K', nodes: [header] }];
        expect(newProblems(before, [{ id: 'color-contrast', help: 'K', nodes: [header] }])).toEqual([]);
        expect(newProblems(before, [{ id: 'link-in-text-block', help: 'L', nodes: [node('.cayu-header')] }]))
            .toEqual([{ rule: 'link-in-text-block', help: 'L', target: '.cayu-header', contrast: null }]);
    });
});

describe('check of the preview', () => {
    it('running, done with what was found, failed, cleared', () => {
        const running = reducer(opened(), cssCheckStarted());
        expect(running.check).toEqual({ state: CHECK.RUNNING, problems: [] });
        const problem = { rule: 'color-contrast', help: 'K', target: '.a', contrast: null };
        expect(reducer(running, cssCheckFinished([problem])).check).toEqual({ state: CHECK.DONE, problems: [problem] });
        expect(reducer(running, cssCheckFailed()).check.state).toBe(CHECK.FAILED);
        expect(reducer(running, cssCheckCleared()).check.state).toBe(CHECK.NONE);
    });
});

describe('check of every page on the accessibility page', () => {
    const page = (pageId) => ({ pageId, view: 'de', title: `Seite ${pageId}`, slug: pageId, hints: [] });
    const problem = { rule: 'color-contrast', help: 'K', target: '.a', contrast: null };

    it('counts every page, keeps only those where the CSS adds problems', () => {
        let state = siteCheck(undefined, cssSiteCheckStarted(2));
        expect(state).toEqual({ state: CSS_SITE_CHECK.RUNNING, done: 0, total: 2, results: [] });
        state = siteCheck(state, cssPageChecked({ page: page('a'), problems: [] }));
        state = siteCheck(state, cssPageChecked({ page: page('b'), problems: [problem, problem] }));
        state = siteCheck(state, cssSiteCheckFinished());
        expect(state.done).toBe(2);
        expect(state.state).toBe(CSS_SITE_CHECK.DONE);
        expect(state.results).toEqual([{ pageId: 'b', view: 'de', title: 'Seite b', slug: 'b', problems: [problem, problem] }]);
        expect(problemCount(state.results)).toBe(2);
    });

    it('a new start forgets the last results; a failure is said', () => {
        const before = siteCheck(siteCheck(undefined, cssSiteCheckStarted(1)), cssPageChecked({ page: page('b'), problems: [problem] }));
        expect(siteCheck(before, cssSiteCheckStarted(3)).results).toEqual([]);
        expect(siteCheck(before, cssSiteCheckFailed()).state).toBe(CSS_SITE_CHECK.FAILED);
    });
});
