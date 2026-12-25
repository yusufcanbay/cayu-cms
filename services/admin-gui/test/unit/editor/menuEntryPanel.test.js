// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key, listenForLangChanged: () => () => {} }));

import { render } from '../../../src/libs/lit-html.js';
import { menuEntryPanel } from '../../../src/domains/editor/boundary/MenuEntryPanel.js';

const pageOf = (id, title) => ({ id, type: 'PAGE', status: 'PUBLISHED', translations: { de: { title, slug: id } } });
const PAGES = [pageOf('p1', 'Start'), pageOf('p2', 'Kontakt')];
const ENTRY = { pageId: 'p1', labels: { de: 'Start' }, level: 0 };

const added = vi.fn();

function draw() {
    render(menuEntryPanel({ menu: 'MAIN', items: [ENTRY], entry: ENTRY, pages: PAGES, site: { defaultLanguage: 'de', languages: ['de'], easyLanguages: [] },
        icons: [], viewLabel: (view) => view, onAddSub: added }), document.body);
}

afterEach(() => {
    render('', document.body);
    added.mockReset();
});

describe('adding an existing page below a menu entry', () => {
    it('addsTheChosenPageEvenWhenThePanelWasDrawnAgainInBetween', async () => {
        draw();
        await userEvent.selectOptions(screen.getByLabelText('editor.menuEntry.addPage'), 'p2');
        // something else on the page was saved or loaded
        draw();
        await userEvent.click(screen.getByRole('button', { name: 'editor.menuEntry.add' }));
        expect(added.mock.calls).toEqual([['p2']]);
    });

    it('addsNothingWithoutAChoice', async () => {
        draw();
        await userEvent.click(screen.getByRole('button', { name: 'editor.menuEntry.add' }));
        expect(added).not.toHaveBeenCalled();
    });
});
