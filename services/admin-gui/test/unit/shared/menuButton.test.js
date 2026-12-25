// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

const useLanguage = vi.hoisted(() => vi.fn());
vi.mock('../../../src/App.js', () => ({ get: (key) => key, listenForLangChanged: () => () => {}, useLanguage }));

import '../../../src/shared/components/LangSelect.js';
import '../../../src/domains/auth/boundary/UserMenu.js';

const trigger = () => screen.getByRole('button', { name: /adminLanguage/ });
const item = (name) => screen.getByRole('menuitemradio', { name });

beforeEach(async () => {
    document.body.append(document.createElement('cayu-lang-select'), document.createElement('cayu-user-menu'), document.createElement('input'));
    await userEvent.click(trigger());
});

afterEach(() => document.body.replaceChildren());

describe('a menu of the top bar', () => {
    it('opensOnTheChosenEntry', () => {
        expect(document.activeElement).toBe(item('Deutsch'));
    });

    it('isWalkedThroughWithTheArrowsRoundAndRound', async () => {
        await userEvent.keyboard('{ArrowDown}');
        expect(document.activeElement).toBe(item('English'));
        await userEvent.keyboard('{ArrowDown}');
        expect(document.activeElement).toBe(item('Deutsch'));
        await userEvent.keyboard('{ArrowUp}');
        expect(document.activeElement).toBe(item('English'));
        await userEvent.keyboard('{Home}');
        expect(document.activeElement).toBe(item('Deutsch'));
        await userEvent.keyboard('{End}');
        expect(document.activeElement).toBe(item('English'));
    });

    it('givesTheFocusBackToItsButtonWithEscapeAndAfterAChoice', async () => {
        await userEvent.keyboard('{Escape}');
        expect(screen.queryByRole('menu')).toBeNull();
        expect(document.activeElement).toBe(trigger());
        await userEvent.keyboard('{Enter}');
        await userEvent.click(item('English'));
        expect(useLanguage).toHaveBeenCalledWith('en');
        expect(document.activeElement).toBe(trigger());
    });

    it('closesWhenTheFocusGoesOnWithTab', async () => {
        await userEvent.tab();
        expect(screen.queryByRole('menu')).toBeNull();
        expect(document.activeElement).not.toBe(document.body);
    });

    it('closesWhenAnotherOneOpensAndLeavesTheFocusThere', async () => {
        await userEvent.click(screen.getAllByRole('button').at(-1));
        expect(screen.getAllByRole('menu')).toHaveLength(1);
        expect(document.activeElement.getAttribute('role')).toBe('menuitem');
    });
});
