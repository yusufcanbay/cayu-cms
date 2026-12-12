import { MENU } from '../../../shared/contracts.js';

/**
 * The text of a warning of a WordPress import ({ kind, values } from core, ImportWarning) in the admin's language: its text filled with its values,
 * a menu of CaYu by its name, and the page it is on in front.
 */
export function importWarningText(warning, get) {
    const values = { ...warning.values };
    if (values.menu === MENU.MAIN || values.menu === MENU.FOOTER) {
        values.menu = get(`menu.${values.menu}`);
    }
    const text = get(`import.warning.${warning.kind}`, values);
    return values.page ? get('import.onPage', { page: values.page, text }) : text;
}
