// @vitest-environment happy-dom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { screen, within } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({
    get: vi.fn((key, params) => params ? `${key}(${JSON.stringify(params)})` : key),
}));

import '../../../src/shared/components/Table/CayuTable.js';

const COLUMNS = [
    { key: 'name',         label: 'Name', sortable: true },
    { key: 'address.city', label: 'City', class: 'pf-col-city' },
    { key: 'x',            label: 'X',    render: (item) => `#${item.name}` },
];

function mount() {
    const table = document.createElement('cayu-table');
    document.body.appendChild(table);
    return table;
}

function collect(table, name) {
    const events = [];
    table.addEventListener(name, (event) => events.push(event.detail));
    return events;
}

const bodyCells  = () => screen.getAllByRole('row').slice(1).flatMap(row => within(row).getAllByRole('cell'));
const pageButton = (key) => screen.getByRole('button', { name: `table.${key}` });

describe('CayuTable (setters and edge cases)', () => {

    afterEach(() => {
        vi.useRealTimers();
        document.body.innerHTML = '';
    });

    it('individualSettersRenderAndFallBackToDefaultsForNull', async () => {
        const table = mount();
        table.columns = COLUMNS;
        table.items = [{ name: 'Anna', address: { city: 'Köln' } }];
        table.total = 1;
        table.page = 0;
        table.size = 10;
        table.sortField = 'name';
        table.sortDir = 'desc';
        table.searchable = true;
        table.emptyKey = 'custom.empty';
        table.loading = false;

        expect(bodyCells().map(cell => cell.textContent.trim())).toEqual(['Anna', 'Köln', '#Anna']);
        expect(bodyCells()[0].className).toBe('');
        expect(bodyCells()[1].className).toBe('pf-col-city');
        expect(screen.getByRole('searchbox', { name: 'table.search' })).not.toBeNull();

        table.columns = null;
        table.items = null;
        table.total = null;
        table.page = null;
        table.size = null;
        table.sortDir = null;
        expect(table._columns).toEqual([]);
        expect(table._items).toEqual([]);
        expect(table._total).toBe(0);
        expect(table._page).toBe(0);
        expect(table._size).toBe(20);
        expect(table._sortDir).toBe('asc');
        expect(table.querySelector('.pf-table-empty').textContent.trim()).toBe('custom.empty');
    });

    it('setAllWithoutArgumentsKeepsTheDefaultsNullValuesFallBack', async () => {
        const table = mount();
        table.setAll();
        expect(table._size).toBe(20);
        table.setAll({ columns: null, items: null, total: null, page: null, size: null, sortDir: null, emptyKey: 'x.empty' });
        expect(table.querySelector('.pf-table-empty').textContent.trim()).toBe('x.empty');
        expect(table._columns).toEqual([]);
        expect(table._size).toBe(20);
        expect(table._sortDir).toBe('asc');
        expect(table.querySelector('.pf-table-count').textContent).toBe('table.total({"total":0})');
    });

    it('showsADashForMissingValuesAndASpinnerWhileLoading', async () => {
        const table = mount();
        table.setAll({ columns: COLUMNS, items: [{ name: 'Bob' }], total: 1 });
        expect(bodyCells()[1].textContent.trim()).toBe('—');
        table.loading = true;
        expect(screen.getByRole('status', { name: 'common.loading' })).not.toBeNull();
    });

    it('sortIconsUnsortedAscendingDescendingClickingTogglesTheDirection', async () => {
        const table = mount();
        const events = collect(table, 'sort-change');
        const user = userEvent.setup();
        const sortName = () => screen.getByRole('button', { name: 'Name' });
        table.setAll({ columns: COLUMNS, items: [], sortField: null });
        await user.click(sortName());
        table.setAll({ sortField: 'name', sortDir: 'asc' });
        await user.click(sortName());
        table.setAll({ sortDir: 'desc' });
        await user.click(sortName());
        expect(events).toEqual([
            { field: 'name', dir: 'asc' },
            { field: 'name', dir: 'desc' },
            { field: 'name', dir: 'asc' },
        ]);
        // Non-sortable header has no click handler
        await user.click(screen.getByRole('columnheader', { name: 'City' }));
        expect(events.length).toBe(3);
    });

    it('debouncesTheSearchInput', async () => {
        vi.useFakeTimers();
        const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
        const table = mount();
        const events = collect(table, 'filter-change');
        table.setAll({ columns: COLUMNS, searchable: true });
        // Typed letter by letter — only the pause after the last one searches
        await user.type(screen.getByRole('searchbox', { name: 'table.search' }), 'Anna', { delay: 50 });
        vi.advanceTimersByTime(399);
        expect(events).toEqual([]);
        vi.advanceTimersByTime(1);
        expect(events).toEqual([{ query: 'Anna' }]);
    });

    it('paginatesFirstPrevNextLastAndPageSize', async () => {
        const table = mount();
        const pages = collect(table, 'page-change');
        const sizes = collect(table, 'size-change');
        table.setAll({ columns: COLUMNS, items: [{ name: 'a' }], total: 45, size: 10, page: 2 });
        expect(table.querySelector('.pf-pagination-info').textContent.trim())
            .toBe('table.pageInfo({"from":21,"to":30,"total":45})');
        const user = userEvent.setup();
        await user.click(pageButton('firstPage'));
        await user.click(pageButton('previousPage'));
        await user.click(pageButton('nextPage'));
        await user.click(pageButton('lastPage'));
        expect(pages).toEqual([{ page: 0 }, { page: 1 }, { page: 3 }, { page: 4 }]);

        await user.selectOptions(screen.getByRole('combobox', { name: 'table.perPageLabel' }), '50');
        expect(sizes).toEqual([{ size: 50 }]);
    });

    it('disablesNavigationOnTheFirstAndLastPage', async () => {
        const table = mount();
        table.setAll({ columns: COLUMNS, items: [], total: 0 });
        expect(['firstPage', 'previousPage', 'nextPage', 'lastPage'].every(key => pageButton(key).disabled)).toBe(true);
        expect(table.querySelector('.pf-pagination-info').textContent.trim())
            .toBe('table.pageInfo({"from":0,"to":0,"total":0})');
    });

    it('aPlainListHasNoFocusableRows', () => {
        const table = mount();
        const clicks = collect(table, 'row-click');
        table.setAll({ columns: COLUMNS, items: [{ name: 'Anna', address: { city: 'Berlin' } }], total: 1, clickable: false });

        const row = screen.getAllByRole('row')[1];
        expect(row.hasAttribute('tabindex')).toBe(false);
        row.click();
        expect(clicks).toEqual([]);
    });

    it('showsThePageWhileTheNumberIsStillCounted', async () => {
        const table = mount();
        const pages = collect(table, 'page-change');
        const items = Array.from({ length: 10 }, (_, index) => ({ name: `n${index}` }));
        table.setAll({ columns: COLUMNS, items, counting: true, size: 10, page: 1 });

        expect(table.querySelector('.pf-table-count').textContent).toBe('table.counting');
        expect(table.querySelector('.pf-pagination-info').textContent.trim()).toBe('table.pageRange({"from":11,"to":20})');
        // a full page may have a next one; the last one is not known yet
        expect(pageButton('nextPage').disabled).toBe(false);
        expect(pageButton('lastPage').disabled).toBe(true);
        await userEvent.setup().click(pageButton('nextPage'));
        expect(pages).toEqual([{ page: 2 }]);

        table.setAll({ items: items.slice(0, 3) });
        expect(pageButton('nextPage').disabled).toBe(true);
        table.setAll({ counting: false, total: 13 });
        expect(table.querySelector('.pf-table-count').textContent).toBe('table.total({"total":13})');
    });
});
