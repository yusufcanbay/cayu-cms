import { AUDIT_ENTITY } from '../../../shared/contracts.js';
import { quoted } from '../../../shared/utils/quoted.js';

/** The filters (for the number of entries) and the whole query (for the page) of the log as it is shown. */
export function auditQuery({ q, type, action, sort, dir, page, size }) {
    const filters = new URLSearchParams({ q });
    if (type) {
        filters.set('type', type);
    }
    if (action) {
        filters.set('action', action);
    }
    const query = new URLSearchParams(filters);
    Object.entries({ sort, dir, page, size }).forEach(([name, value]) => query.set(name, value));
    return { filters, query };
}

/** "Seite „Kontakt“": the name at the time; menus and settings by their own name. translate = get of lit-translate. */
export function auditSubject(event, translate) {
    if (event.entityType === AUDIT_ENTITY.MENU || event.entityType === AUDIT_ENTITY.SITE_SETTING) {
        return translate(`audit.names.${event.entityId}`);
    }
    const type = translate(`audit.types.${event.entityType}`);
    // lit-translate shows an unknown key as [key]: then the kind as the server sent it
    const known = !type.startsWith('[');
    const name = quoted(event.label ?? event.entityId, translate);
    if (known) {
        return `${type} ${name}`;
    }
    return `${event.entityType} ${name}`;
}

/** Who did it: the name, else whether the person was removed meanwhile or the system did it. */
export function auditPerson(event, translate) {
    if (event.userName) {
        return event.userName;
    }
    if (event.userId) {
        return translate('audit.removedPerson');
    }
    return translate('audit.system');
}
