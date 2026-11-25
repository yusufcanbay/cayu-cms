import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { LIMITS, clampWidth, loadWidths, saveWidths } from '../control/ColumnWidths.js';

/** How far an arrow key moves a handle, in pixels; with Shift a bigger step. */
const KEY_STEP = 16;
const KEY_STEP_LARGE = 64;

/**
 * The side columns of the form builder, dragged wider (as in Praxisflow) — only the view: the widths stay in the browser
 * (ColumnWidths), not in the store. host: the element holding .pf-wysiwyg; redraw: draws the page again.
 */
export class ColumnResizer {
    constructor(host, redraw) {
        this.host = host;
        this.redraw = redraw;
        this.columns = loadWidths();
    }

    // dragged widths are free pixel values, so no class can hold them: CSS variables on the grid, its layout stays in .pf-wysiwyg
    apply() {
        const grid = this.host.querySelector('.pf-wysiwyg');
        if (!grid) {
            return;
        }
        this._applyWidth(grid, '--pf-palette-width', this.columns.palette);
        this._applyWidth(grid, '--pf-editor-width', this.columns.editor);
    }

    _applyWidth(grid, name, width) {
        if (width === null) {
            grid.style.removeProperty(name);
        } else {
            grid.style.setProperty(name, `${width}px`);
        }
    }

    _columnElement(column) {
        return this.host.querySelector(column === 'palette' ? '.pf-wysiwyg__palette' : '.pf-wysiwyg__editor');
    }

    _availableFor(column) {
        const grid = this.host.querySelector('.pf-wysiwyg');
        const other = this._columnElement(column === 'palette' ? 'editor' : 'palette');
        if (!grid || !other) {
            return NaN;
        }
        const handles = [...grid.querySelectorAll('.pf-resizer')].reduce((sum, handle) => sum + handle.getBoundingClientRect().width, 0);
        return grid.getBoundingClientRect().width - other.getBoundingClientRect().width - handles;
    }

    _setWidth(column, width) {
        const available = this._availableFor(column);
        this.columns = { ...this.columns, [column]: clampWidth(column, width, available) };
        this.redraw();
    }

    _start(column, event) {
        event.preventDefault();
        const handle = event.currentTarget;
        const startX = event.clientX;
        const startWidth = this._columnElement(column).getBoundingClientRect().width;
        // the palette grows to the right, the editor to the left
        const direction = column === 'palette' ? 1 : -1;
        handle.setPointerCapture?.(event.pointerId);
        handle.classList.add('pf-resizer--active');
        const moveTo = (moved) => this._setWidth(column, startWidth + direction * (moved.clientX - startX));
        const end = () => {
            handle.removeEventListener('pointermove', moveTo);
            handle.removeEventListener('pointerup', end);
            handle.removeEventListener('pointercancel', end);
            handle.classList.remove('pf-resizer--active');
            saveWidths(this.columns);
        };
        handle.addEventListener('pointermove', moveTo);
        handle.addEventListener('pointerup', end);
        handle.addEventListener('pointercancel', end);
    }

    // keyboard: arrow keys move the handle, Home goes back to the default width
    _byKey(column, event) {
        const step = event.shiftKey ? KEY_STEP_LARGE : KEY_STEP;
        const direction = column === 'palette' ? 1 : -1;
        if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
            event.preventDefault();
            const width = this._columnElement(column).getBoundingClientRect().width;
            const towards = event.key === 'ArrowRight' ? step : -step;
            this._setWidth(column, width + towards * direction);
            saveWidths(this.columns);
        } else if (event.key === 'Home') {
            event.preventDefault();
            this._reset(column);
        }
    }

    _reset(column) {
        this.columns = { ...this.columns, [column]: null };
        saveWidths(this.columns);
        this.redraw();
    }

    _width(column) {
        const width = this.columns[column] ?? this._columnElement(column)?.getBoundingClientRect().width;
        return Math.round(width || LIMITS[column].min);
    }

    /** The handle between a side column and the preview. */
    handle(column) {
        const label = get(column === 'palette' ? 'forms.builder.resizePalette' : 'forms.builder.resizeEditor');
        return html`
            <div class="pf-resizer" role="separator" aria-orientation="vertical" tabindex="0"
                aria-valuenow="${this._width(column)}" aria-valuemin="${LIMITS[column].min}" aria-valuemax="${LIMITS[column].max}"
                aria-label="${label}" title="${label}"
                @pointerdown="${(event) => this._start(column, event)}"
                @dblclick="${() => this._reset(column)}"
                @keydown="${(event) => this._byKey(column, event)}"></div>`;
    }
}
