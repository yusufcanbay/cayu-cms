import { describe, expect, it } from 'vitest';
import { appliesWith, choiceOptions, choiceValue } from '../../../src/domains/editor/entity/EditorModel.js';

describe('fields that depend on another', () => {
    const category = { kind: 'choice', when: { field: 'mode', is: 'category' } };

    it('counts always without when, else only while the other field has the value', () => {
        expect(appliesWith({ kind: 'text' }, undefined)).toBe(true);
        expect(appliesWith(category, { mode: 'category' })).toBe(true);
        expect(appliesWith(category, { mode: 'hand' })).toBe(false);
        expect(appliesWith(category, null)).toBe(false);
    });

    it('takes the default of the other field while nothing is chosen (a new block)', () => {
        const level = { mode: { kind: 'choice', default: 'category' } };
        expect(appliesWith(category, {}, level)).toBe(true);
        expect(appliesWith(category, { mode: 'hand' }, level)).toBe(false);
    });
});

describe('choices with labels', () => {
    const field = { kind: 'choice', choices: [{ value: 'torten', label: { de: 'Torten', en: 'Cakes' } }, 3, 'all'] };

    it('takes the label of the view, of its language, else the first — plain ones from the admin texts', () => {
        expect(choiceOptions(field, 'en', String).map(option => option.label)).toEqual(['Cakes', '3', 'all']);
        expect(choiceOptions(field, 'de-x-easy', String)[0].label).toBe('Torten');
        expect(choiceOptions(field, 'fr', String)[0].label).toBe('Torten');
        expect(choiceOptions(field, 'de', (choice) => `#${choice}`)[1]).toEqual({ value: '1', label: '#3' });
    });

    it('keeps only the value of a labelled choice', () => {
        expect(field.choices.map(choiceValue)).toEqual(['torten', 3, 'all']);
    });
});
