import { html, render, nothing } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../icons.js';

/*
 * Server-driven data table (taken from Praxisflow). The parent is responsible for all filtering,
 * sorting and pagination — the table just renders what it receives and
 * emits events when the user interacts.
 *
 * Properties (set via setAll() or individual setters):
 *   columns    — Array<{ key, label, sortable?, class?, render?(item)→Node|string }>
 *   items      — Array<any>  (current page — already sliced by server)
 *   total      — number      (total record count from server)
 *   counting   — boolean     (total still being counted: a long list shows its page first, the number follows;
 *                              "next page" goes by a full page, only "last page" waits for it)
 *   loading    — boolean
 *   page       — number      (0-based current page)
 *   size       — number      (page size)
 *   sortField  — string      (active sort column key)
 *   sortDir    — 'asc'|'desc'
 *   searchable — boolean
 *   emptyKey   — i18n key for empty state
 *   toolbar    — lit template (more controls beside the search, e.g. filters; the parent handles their events)
 *   clickable  — boolean     (rows open something: focusable, Enter/Space; default true — false for a plain list)
 *
 * Events (bubble to parent):
 *   sort-change   → { field, dir }
 *   filter-change → { query }   (debounced 400 ms)
 *   page-change   → { page }
 *   size-change   → { size }
 *   row-click     → { item }
 */
/** How long after the last key press the search is sent (milliseconds): not every letter asks the server. */
const SEARCH_DELAY = 400;
const PAGE_SIZES = [10, 20, 50, 100];

class CayuTable extends HTMLElement {
    constructor() {
        super();
        this._columns    = [];
        this._items      = [];
        this._total      = 0;
        this._loading    = false;
        this._page       = 0;
        this._size       = 20;
        this._sortField  = null;
        this._sortDir    = 'asc';
        this._searchable = false;
        this._emptyKey   = 'table.empty';
        this._clickable  = true;
        this._counting   = false;
        this._toolbar    = null;
        this._query      = '';
        this._debounce   = null;
    }

    set columns(columns)       { this._columns    = columns ?? [];   this._render(); }
    set items(items)           { this._items      = items ?? [];     this._render(); }
    set total(total)           { this._total      = total ?? 0;      this._render(); }
    set counting(counting)     { this._counting   = counting;        this._render(); }
    set loading(loading)       { this._loading    = loading;         this._render(); }
    set page(page)             { this._page       = page ?? 0;       this._render(); }
    set size(size)             { this._size       = size ?? 20;      this._render(); }
    set sortField(sortField)   { this._sortField  = sortField;       this._render(); }
    set sortDir(sortDir)       { this._sortDir    = sortDir ?? 'asc'; this._render(); }
    set searchable(searchable) { this._searchable = searchable;      this._render(); }
    set emptyKey(emptyKey)     { this._emptyKey   = emptyKey;        this._render(); }
    set clickable(clickable)   { this._clickable  = clickable;       this._render(); }
    set toolbar(toolbar)       { this._toolbar    = toolbar;         this._render(); }

    // Several properties at once, one render; properties left out stay as they are
    setAll({ columns, items, total, counting, loading, page, size, sortField, sortDir, searchable, emptyKey, clickable, toolbar } = {}) {
        if (columns    !== undefined) { this._columns    = columns    ?? []; }
        if (items      !== undefined) { this._items      = items      ?? []; }
        if (total      !== undefined) { this._total      = total      ?? 0;  }
        if (counting   !== undefined) { this._counting   = counting;         }
        if (loading    !== undefined) { this._loading    = loading;          }
        if (page       !== undefined) { this._page       = page       ?? 0;  }
        if (size       !== undefined) { this._size       = size       ?? 20; }
        if (sortField  !== undefined) { this._sortField  = sortField;        }
        if (sortDir    !== undefined) { this._sortDir    = sortDir    ?? 'asc'; }
        if (searchable !== undefined) { this._searchable = searchable;       }
        if (emptyKey   !== undefined) { this._emptyKey   = emptyKey;         }
        if (clickable  !== undefined) { this._clickable  = clickable;        }
        if (toolbar    !== undefined) { this._toolbar    = toolbar;          }
        this._render();
    }

    _emit(name, detail) {
        this.dispatchEvent(new CustomEvent(name, { bubbles: true, composed: true, detail }));
    }

    _onSortClick(key) {
        const dir = this._sortField === key && this._sortDir === 'asc' ? 'desc' : 'asc';
        this._emit('sort-change', { field: key, dir });
    }

    _onSearchInput(event) {
        this._query = event.target.value;
        this._render();
        clearTimeout(this._debounce);
        this._debounce = setTimeout(() => {
            this._emit('filter-change', { query: this._query });
        }, SEARCH_DELAY);
    }

    // For screen readers: how the table is sorted by this column
    _ariaSort(key) {
        if (this._sortField !== key) { return 'none'; }
        return this._sortDir === 'asc' ? 'ascending' : 'descending';
    }

    // A row opens with Enter or Space like with a click — the keyboard reaches it with Tab
    _onRowKey(event, item) {
        if (event.key === 'Enter' || event.key === ' ') {
            event.preventDefault();
            this._emit('row-click', { item });
        }
    }

    _sortIcon(key) {
        if (this._sortField !== key) { return icon('arrows-sort', 16); }
        return this._sortDir === 'asc' ? icon('arrow-up', 16) : icon('arrow-down', 16);
    }

    // Value at the column's key — dotted keys reach into nested objects ("patient.name")
    _cellValue(item, column) {
        if (column.render) { return column.render(item); }
        const value = column.key.split('.').reduce((object, key) => object?.[key], item);
        return value ?? '—';
    }

    _render() {
        render(html`
            ${this._searchable ? this._renderSearch() : ''}

            <div class="pf-table-wrap">
                <table class="pf-table">
                    <thead>
                        <tr>
                            ${this._columns.map(column => html`
                                <th class="${column.sortable ? 'pf-table-th--sortable' : ''}"
                                    aria-sort="${column.sortable ? this._ariaSort(column.key) : nothing}"
                                    @click=${column.sortable ? () => this._onSortClick(column.key) : null}>
                                    ${column.sortable ? html`
                                        <button class="pf-table-sort" type="button">
                                            <span class="pf-row pf-row--1">${column.label} ${this._sortIcon(column.key)}</span>
                                        </button>
                                    ` : html`<span class="pf-row pf-row--1">${column.label}</span>`}
                                </th>
                            `)}
                        </tr>
                    </thead>
                    <tbody>
                        ${this._renderRows()}
                    </tbody>
                </table>
            </div>

            ${this._renderFooter()}
        `, this);
    }

    _renderSearch() {
        return html`
            <div class="pf-table-toolbar">
                <label class="pf-search">
                    ${icon('search', 20)}
                    <input class="pf-search__input" type="search"
                           placeholder="${get('table.search')}"
                           aria-label="${get('table.search')}"
                           .value=${this._query}
                           @input=${(event) => this._onSearchInput(event)}>
                </label>
                ${this._toolbar ? html`<div class="pf-table-toolbar__more">${this._toolbar}</div>` : ''}
            </div>
        `;
    }

    // Spinner while loading, the empty text without items, else one row per item
    _renderRows() {
        if (this._loading) {
            return html`
                <tr><td colspan="${this._columns.length}" class="pf-table-center">
                    <div class="pf-spinner pf-spinner--small" role="status" aria-label="${get('common.loading')}"></div>
                </td></tr>
            `;
        }
        if (this._items.length === 0) {
            return html`
                <tr><td colspan="${this._columns.length}" class="pf-table-center pf-table-empty">
                    ${get(this._emptyKey)}
                </td></tr>
            `;
        }
        const cells = (item) => this._columns.map(column => html`
            <td class="${column.class ?? ''}">${this._cellValue(item, column)}</td>
        `);
        // a plain list: rows that open nothing are not in the tab order and say nothing about a click
        if (!this._clickable) {
            return this._items.map(item => html`<tr>${cells(item)}</tr>`);
        }
        return this._items.map(item => html`
            <tr class="pf-table-row" tabindex="0"
                @click=${() => this._emit('row-click', { item })}
                @keydown=${(event) => this._onRowKey(event, item)}>
                ${cells(item)}
            </tr>
        `);
    }

    _renderFooter() {
        // without the number yet: a full page may have a next one, the last one is not known
        const counted = !this._counting;
        const shown   = this._page * this._size + this._items.length;
        const total   = counted ? this._total : shown;
        const maxPage = counted ? Math.max(0, Math.ceil(total / this._size) - 1) : null;
        const from    = total === 0 ? 0 : this._page * this._size + 1;
        const to      = counted ? Math.min(this._page * this._size + this._size, total) : shown;
        const hasNext = counted ? this._page < maxPage : this._items.length === this._size;
        return html`
            <div class="pf-table-footer">
                <span class="pf-table-count">${counted ? get('table.total', { total }) : get('table.counting')}</span>
                <div class="pf-pagination pf-row pf-row--1">
                    <select class="pf-input pf-input--select pf-input--small"
                            aria-label="${get('table.perPageLabel')}"
                            .value=${String(this._size)}
                            @change=${(event) => this._emit('size-change', { size: parseInt(event.target.value, 10) })}>
                        ${PAGE_SIZES.map(pageSize => html`
                            <option value="${pageSize}" ?selected=${this._size === pageSize}>${pageSize}</option>
                        `)}
                    </select>
                    <span class="pf-pagination-sep">${get('table.perPage')}</span>

                    ${this._renderPageButton('table.firstPage', 'chevrons-left', 0, this._page === 0)}
                    ${this._renderPageButton('table.previousPage', 'chevron-left', this._page - 1, this._page === 0)}
                    <span class="pf-pagination-info">
                        ${counted ? get('table.pageInfo', { from, to, total }) : get('table.pageRange', { from, to })}
                    </span>
                    ${this._renderPageButton('table.nextPage', 'chevron-right', this._page + 1, !hasNext)}
                    ${this._renderPageButton('table.lastPage', 'chevrons-right', maxPage ?? 0, !counted || this._page >= maxPage)}
                </div>
            </div>
        `;
    }

    _renderPageButton(labelKey, iconName, page, disabled) {
        return html`
            <button class="pf-icon-btn pf-icon-btn--small" aria-label="${get(labelKey)}" title="${get(labelKey)}" ?disabled=${disabled}
                    @click=${() => this._emit('page-change', { page })}>
                ${icon(iconName, 20)}
            </button>
        `;
    }
}

customElements.define('cayu-table', CayuTable);
export default CayuTable;
