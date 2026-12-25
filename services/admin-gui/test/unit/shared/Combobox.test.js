// @vitest-environment happy-dom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { screen, within } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';
import '../../../src/shared/components/Combobox.js';

const OPTIONS = [
    { value: '',   label: 'Für alle' },
    { value: 'w1', label: 'Erika Beispiel', sublabel: '1958-07-21' },
    { value: 'w2', label: 'Karl Karte', sublabel: '1950-01-01' },
];

/** More than the time zones of the world. */
const TIME_ZONES = 600;

function mount(value = '') {
    const combobox = document.createElement('cayu-combobox');
    document.body.appendChild(combobox);
    combobox.name = 'who';
    combobox.options = OPTIONS;
    combobox.value = value;
    combobox.emptyText = 'Niemand';
    return combobox;
}

// Found the way a user (or screen reader) finds them: the text field is a combobox, the list a listbox
const input  = () => screen.getByRole('combobox');
const list   = () => screen.queryByRole('listbox');
const shown  = () => within(list()).queryAllByRole('option').map(option => option.querySelector('.pf-combobox__label').textContent);
// The arrow is for the mouse only (hidden from screen readers, not in the tab order) — no role to find it by
const arrow  = (combobox) => combobox.querySelector('.pf-combobox__toggle');

let user;

describe('CayuCombobox', () => {
    beforeEach(() => {
        user = userEvent.setup();
    });

    afterEach(() => {
        document.body.innerHTML = '';
        vi.useRealTimers();
    });

    it('showsTheChosenOptionAndEveryOptionOnAClickLikeADropdown', async () => {
        mount('w1');
        expect(input().value).toBe('Erika Beispiel');
        expect(input().getAttribute('aria-expanded')).toBe('false');
        expect(list()).toBeNull();

        await user.click(input());

        expect(input().getAttribute('aria-expanded')).toBe('true');
        expect(shown()).toEqual(['Für alle', 'Erika Beispiel', 'Karl Karte']);
        expect(within(list()).getByRole('option', { selected: true }).textContent).toContain('Erika Beispiel');
        expect(within(list()).getByText('1958-07-21')).not.toBeNull();
    });

    it('showsEveryOptionOfALongList', async () => {
        const combobox = mount();
        combobox.options = Array.from({ length: TIME_ZONES }, (_, index) => ({ value: `z${index}`, label: `Zone ${index}` }));
        await user.click(input());
        expect(shown()).toHaveLength(TIME_ZONES);
    });

    it('typingFiltersByNameOrBirthDateAndAClickChooses', async () => {
        const combobox = mount();
        const changed = vi.fn();
        combobox.addEventListener('combobox-change', (event) => changed(event.detail));
        await user.click(input());

        // The click selected "Für alle" — typing replaces it (Safari used to append)
        await user.type(input(), '1950', { skipClick: true });
        expect(shown()).toEqual(['Karl Karte']);
        await user.click(screen.getByRole('option', { name: /Karl Karte/ }));

        expect(changed).toHaveBeenCalledWith({ value: 'w2' });
        expect(input().value).toBe('Karl Karte');
        expect(list()).toBeNull();
    });

    it('arrowKeysAndEnterChooseEscapeCloses', async () => {
        const combobox = mount();
        const changed = vi.fn();
        combobox.addEventListener('combobox-change', (event) => changed(event.detail.value));
        // Into the field with the keyboard (Tab focuses and opens), then only keys
        await user.tab();
        await user.keyboard('{Escape}');

        await user.keyboard('{ArrowDown}{ArrowDown}');
        // The screen reader follows the highlighted option
        expect(input().getAttribute('aria-activedescendant')).toBe(screen.getByRole('option', { name: /Erika Beispiel/ }).id);
        await user.keyboard('{ArrowUp}{ArrowDown}{Enter}');
        expect(changed).toHaveBeenCalledWith('w1');

        await user.click(input());
        await user.keyboard('{Escape}');
        expect(list()).toBeNull();
    });

    it('aHalfTypedNameIsNoChoiceLeavingShowsTheChosenOneAgain', async () => {
        vi.useFakeTimers();
        user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
        const combobox = mount('w1');
        const changed = vi.fn();
        combobox.addEventListener('combobox-change', changed);
        await user.click(input());
        await user.type(input(), 'Kar');

        // Leave the field with Tab
        await user.tab();
        vi.advanceTimersByTime(200);

        expect(changed).not.toHaveBeenCalled();
        expect(input().value).toBe('Erika Beispiel');
        expect(combobox.value).toBe('w1');
    });

    it('comingBackQuicklyKeepsTheListAndTheTypedText', async () => {
        vi.useFakeTimers();
        user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
        const other = document.createElement('input');
        document.body.appendChild(other);
        mount('w1');

        // Out of the field and straight back in, faster than the list closes after leaving (e.g. Enter in the next field saved)
        await user.click(input());
        await user.click(other);
        await user.click(input());
        await user.type(input(), 'Kar', { skipClick: true });
        vi.advanceTimersByTime(200);

        expect(input().value).toBe('Kar');
        expect(shown()).toEqual(['Karl Karte']);
    });

    it('insideALabelAPickClosesTheListForGood', async () => {
        const label = document.createElement('label');
        label.textContent = 'Für wen?';
        document.body.appendChild(label);
        const combobox = document.createElement('cayu-combobox');
        label.appendChild(combobox);
        combobox.options = OPTIONS;
        // The surrounding label names the field
        await user.click(screen.getByRole('combobox', { name: 'Für wen?' }));

        await user.click(screen.getByRole('option', { name: /Karl Karte/ }));
        expect(list()).toBeNull();
        await user.click(arrow(combobox));
        expect(list()).not.toBeNull();
        await user.click(arrow(combobox));
        expect(list()).toBeNull();
    });

    it('theArrowOpensTheListAgainAfterAPick', async () => {
        const combobox = mount();
        await user.click(input());
        await user.click(screen.getByRole('option', { name: /Karl Karte/ }));
        expect(document.activeElement).toBe(input());

        // Focus never left the field — the arrow must open the list anyway
        await user.click(arrow(combobox));

        expect(list()).not.toBeNull();
    });

    it('theClickThatFocusesKeepsTheTextSelectedTheNextOnePlacesTheCaret', async () => {
        mount('w1');
        const field = input();

        // A click: mousedown focuses (focus selects the text), then the mouseup of the same click
        field.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
        field.focus();
        const mouseUp = new MouseEvent('mouseup', { bubbles: true, cancelable: true });
        field.dispatchEvent(mouseUp);
        expect(mouseUp.defaultPrevented).toBe(true);

        const nextMouseUp = new MouseEvent('mouseup', { bubbles: true, cancelable: true });
        field.dispatchEvent(nextMouseUp);
        expect(nextMouseUp.defaultPrevented).toBe(false);
    });

    it('aFocusByTabDoesNotHoldBackTheNextClick', async () => {
        mount('w1');
        await user.tab();

        // The text is selected for typing, but a later click must place the caret as usual
        const mouseUp = new MouseEvent('mouseup', { bubbles: true, cancelable: true });
        input().dispatchEvent(mouseUp);
        expect(mouseUp.defaultPrevented).toBe(false);
    });

    it('saysSoWhenNothingMatches', async () => {
        mount();
        await user.click(input());
        await user.type(input(), 'zzz');
        expect(shown()).toEqual([]);
        expect(within(list()).getByText('Niemand')).not.toBeNull();
    });

    it('theArrowOpensAndClosesTheList', async () => {
        const combobox = mount();
        await user.click(arrow(combobox));
        expect(document.activeElement).toBe(input());
        expect(list()).not.toBeNull();
        await user.click(arrow(combobox));
        expect(list()).toBeNull();
    });

    it('disabledOpensNothing', async () => {
        const combobox = mount();
        combobox.disabled = true;
        await user.click(input());
        expect(input().disabled).toBe(true);
        expect(list()).toBeNull();
    });
});
