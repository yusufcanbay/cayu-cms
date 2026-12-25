// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';
import '../../../src/shared/components/Field/CayuInput.js';
import '../../../src/shared/components/Field/CayuSelect.js';
import '../../../src/shared/components/Field/CayuCheckbox.js';

/** The longest name of a website (core: SiteSettings, 100 characters). */
const NAME_MAX = 100;

function mount(tag, props, attributes = {}) {
    const field = document.createElement(tag);
    Object.entries(attributes).forEach(([name, value]) => field.setAttribute(name, value));
    Object.assign(field, props);
    document.body.appendChild(field);
    return field;
}

afterEach(() => {
    document.body.innerHTML = '';
});

describe('cayu-input', () => {
    it('isFoundByItsLabelAndDescribedByItsHint', () => {
        mount('cayu-input', { label: 'Name', hint: 'Steht oben auf jeder Seite', value: 'Praxis' }, { required: '', maxlength: String(NAME_MAX) });
        const input = screen.getByRole('textbox', { name: /Name/ });
        expect(input.value).toBe('Praxis');
        expect(input.required).toBe(true);
        expect(input.maxLength).toBe(NAME_MAX);
        const hint = document.getElementById(input.getAttribute('aria-describedby'));
        expect(hint.textContent).toBe('Steht oben auf jeder Seite');
    });

    it('saysEveryKeyTypedAsFieldChange', async () => {
        const field = mount('cayu-input', { label: 'Name' });
        const changes = vi.fn();
        field.addEventListener('field-change', (event) => changes(event.detail.value));
        await userEvent.type(screen.getByRole('textbox', { name: 'Name' }), 'Ab');
        expect(changes).toHaveBeenLastCalledWith('Ab');
        expect(field.value).toBe('Ab');
    });

    it('marksAnErrorAndPointsToIt', () => {
        const field = mount('cayu-input', { label: 'Adresse', hint: 'z. B. kontakt', error: 'Nur Buchstaben' });
        const input = screen.getByRole('textbox', { name: 'Adresse' });
        expect(input.getAttribute('aria-invalid')).toBe('true');
        expect(field.classList.contains('pf-field--error')).toBe(true);
        const described = input.getAttribute('aria-describedby').split(' ').map((id) => document.getElementById(id).textContent);
        expect(described).toEqual(['z. B. kontakt', 'Nur Buchstaben']);

        field.error = null;
        expect(input.hasAttribute('aria-invalid')).toBe(false);
        expect(input.getAttribute('aria-describedby')).toBe(`${field.controlId}-hint`);
        expect(field.classList.contains('pf-field--error')).toBe(false);
    });

    it('keepsAGivenIdForTheControl', () => {
        mount('cayu-input', { label: 'Name' }, { 'control-id': 'cayu-settings-name' });
        expect(document.getElementById('cayu-settings-name').tagName).toBe('INPUT');
    });
});

describe('cayu-select', () => {
    const options = [{ value: '', label: 'Alle' }, { value: 'DELETE', label: 'gelöscht' }];

    it('showsTheChosenOptionAndSaysAnotherChoice', async () => {
        const field = mount('cayu-select', { label: 'Aktion', options, value: 'DELETE' });
        const select = screen.getByRole('combobox', { name: 'Aktion' });
        expect(select.value).toBe('DELETE');
        const changes = vi.fn();
        field.addEventListener('field-change', (event) => changes(event.detail.value));
        await userEvent.selectOptions(select, '');
        expect(changes).toHaveBeenCalledWith('');
    });

    it('showsTheValueSetFromOutsideEvenAfterAChoice', async () => {
        const field = mount('cayu-select', { label: 'Aktion', options, value: 'DELETE' });
        const select = screen.getByRole('combobox', { name: 'Aktion' });
        await userEvent.selectOptions(select, '');
        // the choice was refused: the page sets the old value again
        field.value = 'DELETE';
        expect(select.value).toBe('DELETE');
    });
});

describe('cayu-checkbox', () => {
    it('isTickedByItsLabel', async () => {
        const field = mount('cayu-checkbox', { label: 'Für Suchmaschinen', hint: 'Google und andere', checked: false });
        const changes = vi.fn();
        field.addEventListener('field-change', (event) => changes(event.detail.value));
        await userEvent.click(screen.getByText('Für Suchmaschinen'));
        expect(changes).toHaveBeenCalledWith(true);
        expect(screen.getByRole('checkbox', { name: 'Für Suchmaschinen' }).checked).toBe(true);
    });

    it('showsTheStateSetFromOutsideEvenAfterAClick', async () => {
        const field = mount('cayu-checkbox', { label: 'Für Suchmaschinen', checked: false });
        const box = screen.getByRole('checkbox', { name: 'Für Suchmaschinen' });
        await userEvent.click(box);
        // the click was refused: the page sets the old state again
        field.checked = false;
        expect(box.checked).toBe(false);
    });
});
