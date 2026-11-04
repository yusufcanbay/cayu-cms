/**
 * The options a combobox shows for what was typed (pure, for cayu-combobox — adapted from bridge-gui-Projekt's
 * ComboboxFilter): all of them for an empty query, otherwise those whose label or sublabel contains it
 * (case-insensitive), at most {@code limit}.
 *
 * @param {Array<{ value: string, label: string, sublabel?: string }>} options
 */
export const filterOptions = (options, query, limit = 50) => {
    const needle = (query ?? '').trim().toLowerCase();
    return (options ?? [])
        .filter(option => !needle
            || (option.label ?? '').toLowerCase().includes(needle)
            || (option.sublabel ?? '').toLowerCase().includes(needle))
        .slice(0, limit);
};

/** The label of the selected value, '' when nothing (or an unknown value) is selected. */
export const labelOf = (options, value) => (options ?? []).find(option => option.value === value)?.label ?? '';
