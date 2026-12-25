import { describe, expect, it } from 'vitest';
import { PALETTE_TYPES, answerCount, changeType, changeableTypes, conditionTargets, consentStep, conditionTypesFor, dropBrokenConditions, hasConsent, move,
    newCondition, newField, normalize, removeField }
    from '../../src/domains/forms/entity/FormModel.js';

const definition = () => normalize({ steps: [
    { id: 's1', title: { de: 'Anliegen' }, fields: [
        { id: 'topic', type: 'select', label: { de: 'Anliegen' }, options: [{ value: 'termin', label: {} }, { value: 'frage', label: {} }] },
        { id: 'info', type: 'note', label: { de: 'Hinweis' } },
        { id: 'date', type: 'date', label: { de: 'Wunschtermin' }, condition: { field: 'topic', type: 'equals', value: 'termin' } },
    ] },
    { id: 's2', title: {}, fields: [{ id: 'phone', type: 'phone', label: { de: 'Telefon' } }] },
] });

describe('FormModel', () => {
    it('readsTheOlderShapeAsOneStep', () => {
        const normalized = normalize({ fields: [{ id: 'name', type: 'text', label: {} }], submitLabel: { de: 'Los' } });
        expect(normalized.steps).toEqual([{ id: 's1', title: {}, fields: [{ id: 'name', type: 'text', label: {} }] }]);
        expect(normalized.fields).toBeUndefined();
        expect(normalized.submitLabel).toEqual({ de: 'Los' });
    });

    it('newFieldsGetAFreeIdAndWhatTheirTypeNeeds', () => {
        const form = definition();
        expect(newField(form, 'select', 'de', 'Auswahl')).toMatchObject({ id: 'feld-5', type: 'select', required: false,
            label: { de: 'Auswahl' }, options: [{ value: 'option-1' }, { value: 'option-2' }] });
        expect(newField(form, 'note', 'de', 'Hinweis')).not.toHaveProperty('required');
    });

    it('changingTheTypeDropsWhatItDoesNotHave', () => {
        const field = { id: 'a', type: 'select', label: {}, required: true, options: [{ value: 'x' }] };
        changeType(field, 'text');
        expect(field).toEqual({ id: 'a', type: 'text', label: {}, required: true, maxLength: 200 });
        changeType(field, 'note');
        expect(field).toEqual({ id: 'a', type: 'note', label: {} });
    });

    it('conditionsOnlyLookAtEarlierFieldsWithAnAnswer', () => {
        const form = definition();
        expect(conditionTargets(form, 'date').map(group => group.fields.map(field => field.id))).toEqual([['topic']]);
        // a field of a later step: everything with an answer before it
        expect(conditionTargets(form, 'phone').map(group => group.fields.map(field => field.id))).toEqual([['topic', 'date']]);
        expect(conditionTypesFor({ type: 'select' })).toEqual(['equals', 'in', 'filled', 'empty']);
        expect(conditionTypesFor({ type: 'checkbox' })).toEqual(['filled', 'empty']);
        expect(newCondition({ id: 'topic', type: 'select', options: [{ value: 'termin' }] })).toEqual({ field: 'topic', type: 'equals', value: 'termin' });
    });

    it('removingAFieldRemovesTheConditionsOnIt', () => {
        const form = definition();
        removeField(form, 'topic');
        expect(form.steps[0].fields.map(field => field.id)).toEqual(['info', 'date']);
        expect(dropBrokenConditions(form)).toEqual(['date']);
        expect(form.steps[0].fields[1].condition).toBeUndefined();
    });

    it('dropsTheLinkAndTheAutofillTheNewTypeDoesNotHave', () => {
        const checkbox = { id: 'terms', type: 'checkbox', label: {}, linkPageId: 'p1', linkLabel: { de: 'Bedingungen' } };
        changeType(checkbox, 'text');
        expect(checkbox).toEqual({ id: 'terms', type: 'text', label: {}, required: false, maxLength: 200 });

        const mail = { id: 'mail', type: 'email', label: {}, autocomplete: 'email' };
        changeType(mail, 'text');
        expect(mail.autocomplete).toBe('email');
        changeType(mail, 'checkbox');
        expect(mail.autocomplete).toBeUndefined();
    });

    it('movesWithinBoundsAndCountsAnswers', () => {
        const items = ['a', 'b', 'c'];
        expect(move(items, 0, 2)).toBe(true);
        expect(items).toEqual(['b', 'c', 'a']);
        expect(move(items, 0, 3)).toBe(false);
        expect(answerCount(definition())).toBe(3);
        expect(answerCount({ fields: [{ id: 'a', type: 'text' }] })).toBe(1);
    });

    it('theConsentIsAddedOnceKeepsItsIdAndIsNoQuestion', () => {
        const form = definition();
        expect(hasConsent(form)).toBe(false);
        // a group of its own, not among the fields of the palette
        expect(PALETTE_TYPES).not.toContain('consent');
        expect(consentStep(form)).toBeNull();
        const consent = newField(form, 'consent', 'de', 'Einwilligung Datenschutz');
        // no label of its own: the website says the usual sentence
        expect(consent).toEqual({ id: 'consent', type: 'consent', label: {}, required: true });
        form.steps[1].fields.push(consent);
        expect(hasConsent(form)).toBe(true);
        expect(consentStep(form).id).toBe('s2');
        // it stays what it is, no other field becomes it
        changeType(consent, 'text');
        expect(consent.type).toBe('consent');
        expect(changeableTypes(form.steps[0].fields[0])).not.toContain('consent');
        // nothing to decide on, and not counted as a question
        const phone = form.steps[1].fields[0];
        form.steps[1].fields.reverse();
        expect(conditionTargets(form, phone.id).flatMap(group => group.fields).map(field => field.id)).not.toContain('consent');
        expect(answerCount(form)).toBe(3);
    });
});
