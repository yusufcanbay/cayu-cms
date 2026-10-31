import { describe, expect, it } from 'vitest';
import { answerCount, changeType, conditionTargets, conditionTypesFor, move, newCondition, newField, normalize, removeField }
    from '../../src/domains/forms/control/FormModel.js';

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
        expect(form.steps[0].fields[1].condition).toBeUndefined();
    });

    it('movesWithinBoundsAndCountsAnswers', () => {
        const items = ['a', 'b', 'c'];
        expect(move(items, 0, 2)).toBe(true);
        expect(items).toEqual(['b', 'c', 'a']);
        expect(move(items, 0, 3)).toBe(false);
        expect(answerCount(definition())).toBe(3);
        expect(answerCount({ fields: [{ id: 'a', type: 'text' }] })).toBe(1);
    });
});
