import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.response?.data?.code ?? null, details: err?.response?.data?.details ?? {},
        cancelled: false, fallbackKey }) }));

import { get as apiGet, put, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { FORM, MAX_LENGTH_LIMIT, MIN_LENGTH, STEP, activeStep, anyText, clampMaxLength, conditionLabel, placeOf, putText, saveErrorKey,
    selectionInStep, textHolder, textIn } from '../../../src/domains/forms/entity/FormBuilder.js';
import { findField } from '../../../src/domains/forms/entity/FormModel.js';
import { autofillChosen, conditionChanged, consentChosen, conditionValueChosen, conditionValueTicked, fieldAdded, fieldMoved, fieldMovedToStep, fieldRemoved,
    fieldTypeChanged, formChanged, linkPageChosen, maxLengthChanged, optionAdded, optionRemoved, partChosen, privacyPageChosen, requiredChanged,
    stepAdded, stepChosen, stepMoved, stepRemoved, textChanged, viewChosen } from '../../../src/domains/forms/entity/FormBuilderSlice.js';
import { openFormBuilder, removeForm, saveFormDraft } from '../../../src/domains/forms/control/FormBuilderRequests.js';

/** A form in two steps: what the visit is about (a choice), then a date only for an appointment. */
const definition = () => ({ steps: [
    { id: 's1', title: { de: 'Anliegen' }, fields: [
        { id: 'feld-1', type: 'select', label: { de: 'Anliegen' }, required: true,
            options: [{ value: 'option-1', label: { de: 'Termin' } }, { value: 'option-2', label: { de: 'Rezept' } }] },
        { id: 'feld-2', type: 'text', label: { en: 'Name' }, required: false, maxLength: 200 },
    ] },
    { id: 's2', title: {}, fields: [
        { id: 'feld-3', type: 'date', label: { de: 'Wunschtag' }, condition: { field: 'feld-1', type: 'equals', value: 'option-1' } },
    ] },
] });

/** The version of the form as loaded, and after the next save. */
const LOADED = 4;
const NEXT = 5;
const FORM_SAVED = { id: 'f1', name: 'Termin', recipientEmail: 'praxis@example.org', definition: definition(), version: LOADED };
const SITE = { defaultLanguage: 'de', languages: ['de', 'en'] };

/** The texts: a reason why a form was refused exists only for a missing label. */
const translate = (key) => (key === 'forms.invalidDetail.label' ? 'Jedes Feld braucht eine Beschriftung' : `[${key}]`);

const answer = (data) => Promise.resolve({ data });
const refused = (code, details) => Promise.reject({ response: { data: { code, details } } });

const builder = () => store.getState().formBuilder;
const draft = () => builder().form.definition;

/** The form opened in the builder, as the server has it. */
async function openTheForm() {
    apiGet.mockImplementation((url) => {
        if (url === '/api/admin/forms/f1') {
            return answer(structuredClone(FORM_SAVED));
        }
        if (url === '/api/admin/settings/site') {
            return answer(SITE);
        }
        return answer(url === '/api/admin/pages' ? [] : { pageId: null });
    });
    await store.dispatch(openFormBuilder('f1'));
}

describe('FormBuilder', () => {
    it('showsATextInTheLanguageOrElseAnother', () => {
        expect(textIn({ de: 'Name' }, 'de')).toBe('Name');
        expect(textIn(undefined, 'de')).toBe('');
        expect(anyText({ en: 'Name' }, 'de')).toBe('Name');
        expect(anyText({}, 'de')).toBe('');
    });

    it('findsWhatHoldsATextAndLeavesAnEmptyOneOut', () => {
        const form = definition();
        expect(textHolder(form, {})).toBe(form);
        expect(textHolder(form, { step: 's2' })).toBe(form.steps[1]);
        expect(textHolder(form, { field: 'feld-1' })).toBe(form.steps[0].fields[0]);
        expect(textHolder(form, { field: 'feld-1', option: 1 })).toBe(form.steps[0].fields[0].options[1]);

        const holder = { label: { de: 'Alt', en: 'Old' } };
        putText(holder, 'label', 'de', 'Neu');
        putText(holder, 'label', 'en', '  ');
        putText(holder, 'hint', 'de', 'Hilfe');
        expect(holder).toEqual({ label: { de: 'Neu' }, hint: { de: 'Hilfe' } });
    });

    it('knowsTheStepShownAndWhereAFieldStands', () => {
        const form = definition();
        expect(activeStep(form, 's2').id).toBe('s2');
        expect(activeStep(form, 'gone').id).toBe('s1');
        expect(placeOf(form, { id: 'feld-2' })).toEqual({ step: form.steps[0], index: 1 });
    });

    it('letsAChosenFieldMakeWayWhenItsStepIsNoLongerShown', () => {
        const form = definition();
        expect(selectionInStep(form, 'feld-1', form.steps[1])).toBe(STEP);
        expect(selectionInStep(form, 'feld-3', form.steps[1])).toBe('feld-3');
        expect(selectionInStep(form, FORM, form.steps[1])).toBe(FORM);
    });

    it('namesTheConditionOfAField', () => {
        const form = definition();
        const date = form.steps[1].fields[0];
        expect(conditionLabel(form, date, 'de')).toEqual({ key: 'forms.builder.conditionShort.equals', values: { field: 'Anliegen', values: 'Termin' } });
        date.condition = { field: 'feld-1', type: 'in', values: ['option-1', 'option-2'] };
        expect(conditionLabel(form, date, 'de').values.values).toBe('Termin, Rezept');
    });

    it('saysWhichFieldTheServerRefused', () => {
        expect(saveErrorKey({ code: 'form.invalid', details: { field: 'label' } }, translate)).toBe('forms.invalidDetail.label');
        expect(saveErrorKey({ code: 'form.invalid', details: { field: 'unknown' } }, translate)).toBe('forms.invalid');
        expect(saveErrorKey({ code: null, details: {} }, translate)).toBe('forms.invalid');
        expect(saveErrorKey({ code: 'versionConflict', details: {} }, translate)).toBe('forms.versionConflict');
    });

    it('keepsTheMaximumLengthWithinItsLimits', () => {
        // above the server's limit, nothing typed, and a length in between that stays as typed
        const IN_BETWEEN = 80;
        expect(clampMaxLength(String(MAX_LENGTH_LIMIT + 1))).toBe(MAX_LENGTH_LIMIT);
        expect(clampMaxLength('')).toBe(MIN_LENGTH);
        expect(clampMaxLength(String(IN_BETWEEN))).toBe(IN_BETWEEN);
    });
});

describe('FormBuilderSlice', () => {
    beforeEach(async () => {
        vi.clearAllMocks();
        await openTheForm();
    });

    it('opensTheFormInTheFirstRealLanguageAtItsFirstStep', () => {
        expect(builder()).toMatchObject({ loading: false, view: 'de', activeStepId: 's1', selected: FORM, dirty: false });
        expect(store.getState().site.site).toEqual(SITE);
    });

    it('marksEveryChangeAndTakesTextsInTheLanguageEdited', () => {
        store.dispatch(viewChosen('en'));
        store.dispatch(textChanged({ target: { field: 'feld-1' }, key: 'label', value: 'Reason' }));
        store.dispatch(formChanged({ key: 'recipientEmail', value: 'neu@example.org' }));
        store.dispatch(privacyPageChosen('p1'));
        expect(findField(draft(), 'feld-1').label).toEqual({ de: 'Anliegen', en: 'Reason' });
        expect(builder().form.recipientEmail).toBe('neu@example.org');
        expect(draft().consentPageId).toBe('p1');
        expect(builder().dirty).toBe(true);

        store.dispatch(privacyPageChosen(''));
        expect(draft().consentPageId).toBeUndefined();
    });

    it('addsMovesAndRemovesSteps', () => {
        store.dispatch(stepAdded({ title: 'Neuer Schritt' }));
        expect(draft().steps.map(step => step.id)).toEqual(['s1', 's2', 'schritt-3']);
        expect(builder()).toMatchObject({ activeStepId: 'schritt-3', selected: STEP });

        store.dispatch(stepMoved({ from: 2, to: 0 }));
        expect(draft().steps[0].title).toEqual({ de: 'Neuer Schritt' });

        store.dispatch(stepChosen('s1'));
        store.dispatch(stepRemoved());
        // the date looked at the choice of the removed step: its condition goes with it
        expect(draft().steps.map(step => step.id)).toEqual(['schritt-3', 's2']);
        expect(findField(draft(), 'feld-3').condition).toBeUndefined();
        expect(builder()).toMatchObject({ activeStepId: 'schritt-3', selected: FORM });
    });

    it('theConsentIsAddedAtTheEndOfTheLastStepOnceThenChosenWhereItIs', () => {
        store.dispatch(stepChosen('s1'));
        store.dispatch(consentChosen());
        expect(draft().steps[1].fields.map(field => field.id)).toEqual(['feld-3', 'consent']);
        expect(builder()).toMatchObject({ activeStepId: 's2', selected: 'consent', dirty: true });

        store.dispatch(stepChosen('s1'));
        store.dispatch(consentChosen());
        // there already: only shown, not twice
        expect(draft().steps.flatMap(step => step.fields).filter(field => field.id === 'consent')).toHaveLength(1);
        expect(builder()).toMatchObject({ activeStepId: 's2', selected: 'consent' });
    });

    it('addsAFieldToTheStepShownAndChoosesIt', () => {
        store.dispatch(stepChosen('s2'));
        store.dispatch(fieldAdded({ type: 'email', label: 'E-Mail' }));
        expect(draft().steps[1].fields.map(field => field.id)).toEqual(['feld-3', 'feld-4']);
        expect(builder().selected).toBe('feld-4');

        store.dispatch(fieldRemoved({ id: 'feld-4' }));
        expect(draft().steps[1].fields).toHaveLength(1);
        expect(builder().selected).toBe(FORM);
    });

    it('movesFieldsWithinAndBetweenSteps', () => {
        store.dispatch(fieldMoved({ stepId: 's1', from: 0, to: 1 }));
        expect(draft().steps[0].fields.map(field => field.id)).toEqual(['feld-2', 'feld-1']);

        store.dispatch(partChosen('feld-2'));
        store.dispatch(fieldMovedToStep({ id: 'feld-2', stepId: 's2' }));
        expect(draft().steps[1].fields.map(field => field.id)).toEqual(['feld-3', 'feld-2']);
        expect(builder().activeStepId).toBe('s2');
    });

    it('changesTheSettingsOfAField', () => {
        store.dispatch(requiredChanged({ id: 'feld-2', required: true }));
        store.dispatch(autofillChosen({ id: 'feld-2', autocomplete: 'name' }));
        store.dispatch(maxLengthChanged({ id: 'feld-2', maxLength: String(MAX_LENGTH_LIMIT + 1) }));
        expect(findField(draft(), 'feld-2')).toMatchObject({ required: true, autocomplete: 'name', maxLength: MAX_LENGTH_LIMIT });

        store.dispatch(autofillChosen({ id: 'feld-2', autocomplete: '' }));
        expect(findField(draft(), 'feld-2').autocomplete).toBeUndefined();

        store.dispatch(fieldTypeChanged({ id: 'feld-2', type: 'checkbox' }));
        expect(findField(draft(), 'feld-2').maxLength).toBeUndefined();
        store.dispatch(linkPageChosen({ id: 'feld-2', pageId: 'p1' }));
        store.dispatch(textChanged({ target: { field: 'feld-2' }, key: 'linkLabel', value: 'Bedingungen' }));
        store.dispatch(linkPageChosen({ id: 'feld-2', pageId: '' }));
        expect(findField(draft(), 'feld-2').linkPageId).toBeUndefined();
        expect(findField(draft(), 'feld-2').linkLabel).toBeUndefined();
    });

    it('addsAndRemovesAnswersOfAChoice', () => {
        store.dispatch(optionAdded({ id: 'feld-1' }));
        expect(findField(draft(), 'feld-1').options.map(option => option.value)).toEqual(['option-1', 'option-2', 'option-3']);
        store.dispatch(textChanged({ target: { field: 'feld-1', option: 2 }, key: 'label', value: 'Frage' }));
        expect(findField(draft(), 'feld-1').options[2].label).toEqual({ de: 'Frage' });
        store.dispatch(optionRemoved({ id: 'feld-1', index: 0 }));
        expect(findField(draft(), 'feld-1').options.map(option => option.value)).toEqual(['option-2', 'option-3']);
    });

    it('showsAFieldAlwaysOrOnlyForCertainAnswers', () => {
        store.dispatch(conditionValueChosen({ id: 'feld-3', value: 'option-2' }));
        expect(findField(draft(), 'feld-3').condition.value).toBe('option-2');

        store.dispatch(conditionChanged({ id: 'feld-3', condition: { field: 'feld-1', type: 'in', values: [] } }));
        store.dispatch(conditionValueTicked({ id: 'feld-3', value: 'option-1', ticked: true }));
        store.dispatch(conditionValueTicked({ id: 'feld-3', value: 'option-2', ticked: true }));
        store.dispatch(conditionValueTicked({ id: 'feld-3', value: 'option-1', ticked: false }));
        expect(findField(draft(), 'feld-3').condition.values).toEqual(['option-2']);

        store.dispatch(conditionChanged({ id: 'feld-3', condition: null }));
        expect(findField(draft(), 'feld-3').condition).toBeUndefined();
    });

    it('showsTheStepWhenItsFieldIsNoLongerInView', () => {
        store.dispatch(partChosen('feld-1'));
        store.dispatch(stepChosen('s2'));
        expect(builder()).toMatchObject({ activeStepId: 's2', selected: STEP });
    });
});

describe('a condition that no longer fits', () => {
    beforeEach(async () => {
        vi.clearAllMocks();
        await openTheForm();
    });

    const condition = () => findField(draft(), 'feld-3').condition;

    it.each([
        ['its answer deleted', () => optionRemoved({ id: 'feld-1', index: 0 })],
        ['its choice made a text', () => fieldTypeChanged({ id: 'feld-1', type: 'text' })],
        ['its choice made a note', () => fieldTypeChanged({ id: 'feld-1', type: 'note' })],
        ['its choice deleted', () => fieldRemoved({ id: 'feld-1' })],
        ['its step moved before the choice', () => stepMoved({ from: 1, to: 0 })],
    ])('goes and says so: %s', (_, change) => {
        store.dispatch(change());
        expect(condition()).toBeUndefined();
        expect(builder().alwaysShown).toEqual(['feld-3']);

        // said until the next change
        store.dispatch(formChanged({ key: 'name', value: 'Neu' }));
        expect(builder().alwaysShown).toEqual([]);
    });

    it('goesWhenTheFieldMovesAboveItsChoice', () => {
        store.dispatch(fieldMovedToStep({ id: 'feld-3', stepId: 's1' }));
        expect(condition()).toBeDefined();
        // right below the choice it still fits, above it not
        store.dispatch(fieldMoved({ stepId: 's1', from: 2, to: 1 }));
        expect(condition()).toBeDefined();
        store.dispatch(fieldMoved({ stepId: 's1', from: 1, to: 0 }));
        expect(condition()).toBeUndefined();
        expect(builder().alwaysShown).toEqual(['feld-3']);
    });

    it('staysWhenAnotherAnswerIsDeletedAndLosesOnlyThatOne', () => {
        store.dispatch(optionRemoved({ id: 'feld-1', index: 1 }));
        expect(condition()).toEqual({ field: 'feld-1', type: 'equals', value: 'option-1' });

        store.dispatch(optionAdded({ id: 'feld-1' }));
        const values = findField(draft(), 'feld-1').options.map(option => option.value);
        store.dispatch(conditionChanged({ id: 'feld-3', condition: { field: 'feld-1', type: 'in', values } }));
        store.dispatch(optionRemoved({ id: 'feld-1', index: 0 }));
        expect(condition().values).toEqual([values[1]]);
        expect(builder().alwaysShown).toEqual([]);

        store.dispatch(optionAdded({ id: 'feld-1' }));
        store.dispatch(optionRemoved({ id: 'feld-1', index: 0 }));
        expect(condition()).toBeUndefined();
    });

    it('staysWhileItsAnswersAreStillBeingChosen', () => {
        store.dispatch(conditionChanged({ id: 'feld-3', condition: { field: 'feld-1', type: 'in', values: [] } }));
        expect(condition()).toEqual({ field: 'feld-1', type: 'in', values: [] });
    });

    it('filledOrEmptyStaysWhenAChoiceBecomesAText', () => {
        store.dispatch(conditionChanged({ id: 'feld-3', condition: { field: 'feld-1', type: 'filled' } }));
        store.dispatch(fieldTypeChanged({ id: 'feld-1', type: 'text' }));
        expect(condition()).toEqual({ field: 'feld-1', type: 'filled' });
    });
});

describe('FormBuilderRequests', () => {
    beforeEach(async () => {
        vi.clearAllMocks();
        await openTheForm();
    });

    it('savesTheFormAsAWholeAndIsNoLongerChanged', async () => {
        store.dispatch(formChanged({ key: 'name', value: 'Termine' }));
        put.mockReturnValueOnce(answer({ ...FORM_SAVED, name: 'Termine' }));
        await store.dispatch(saveFormDraft());
        expect(put).toHaveBeenCalledWith('/api/admin/forms/f1', { name: 'Termine', recipientEmail: FORM_SAVED.recipientEmail, definition: definition(),
            version: LOADED });
        expect(builder()).toMatchObject({ saving: false, dirty: false, message: 'forms.saved' });
    });

    it('keepsTheChangesWhenTheServerRefuses', async () => {
        store.dispatch(formChanged({ key: 'name', value: 'Termine' }));
        put.mockReturnValueOnce(refused('form.invalid', { field: 'label' }));
        await store.dispatch(saveFormDraft());
        expect(builder()).toMatchObject({ saving: false, dirty: true, error: { code: 'form.invalid', details: { field: 'label' } } });
    });

    it('keepsWhatIsTypedWhileTheFormIsBeingSaved', async () => {
        store.dispatch(formChanged({ key: 'name', value: 'Termine' }));
        put.mockReturnValueOnce(answer({ ...FORM_SAVED, name: 'Termine' }));
        const saving = store.dispatch(saveFormDraft());
        store.dispatch(formChanged({ key: 'name', value: 'Termine und Rezepte' }));
        store.dispatch(textChanged({ target: { field: 'feld-1' }, key: 'label', value: 'Worum geht es?' }));
        await saving;
        expect(builder()).toMatchObject({ saving: false, dirty: true, message: null, form: { name: 'Termine und Rezepte' } });
        expect(findField(draft(), 'feld-1').label.de).toBe('Worum geht es?');
    });

    it('savesWhatWasTypedMeanwhileOnTopOfTheVersionJustSaved', async () => {
        store.dispatch(formChanged({ key: 'name', value: 'Termine' }));
        put.mockReturnValueOnce(answer({ ...FORM_SAVED, name: 'Termine', version: NEXT }));
        const saving = store.dispatch(saveFormDraft());
        store.dispatch(formChanged({ key: 'name', value: 'Termine und Rezepte' }));
        await saving;
        // else the own save before would count as somebody else's
        put.mockReturnValueOnce(answer({ ...FORM_SAVED, name: 'Termine und Rezepte' }));
        await store.dispatch(saveFormDraft());
        expect(put.mock.lastCall[1]).toMatchObject({ name: 'Termine und Rezepte', version: NEXT });
    });

    it('leavesWithoutAskingOnceDeletedButSaysWhenAPageStillUsesIt', async () => {
        remove.mockReturnValueOnce(refused('form.inUse', {}));
        await store.dispatch(removeForm());
        expect(builder().error.code).toBe('form.inUse');

        store.dispatch(formChanged({ key: 'name', value: 'Termine' }));
        remove.mockReturnValueOnce(answer(null));
        await store.dispatch(removeForm());
        expect(builder().dirty).toBe(false);
    });

    it('saysWhenTheFormCannotBeLoaded', async () => {
        apiGet.mockReturnValue(Promise.reject(new Error('offline')));
        await store.dispatch(openFormBuilder('f1'));
        expect(builder()).toMatchObject({ loading: false, form: null, error: { fallbackKey: 'errors.load' } });
    });
});
