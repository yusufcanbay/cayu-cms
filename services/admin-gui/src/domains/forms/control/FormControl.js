import { get, post, put, remove } from '../../../shared/services/Action.js';

export const loadForms  = ()         => get('/api/admin/forms').then(r => r.data);
export const loadForm   = (id)       => get(`/api/admin/forms/${id}`).then(r => r.data);
export const createForm = (form)     => post('/api/admin/forms', form).then(r => r.data);
export const saveForm   = (id, form) => put(`/api/admin/forms/${id}`, form).then(r => r.data);
export const deleteForm = (id)       => remove(`/api/admin/forms/${id}`);

export const FIELD_TYPES = ['text', 'email', 'phone', 'textarea', 'select', 'checkbox', 'date', 'number'];
export const AUTOCOMPLETE = ['name', 'given-name', 'family-name', 'email', 'tel', 'street-address', 'postal-code',
    'address-level2', 'organization', 'bday'];

/** Next free id "feld-1", "feld-2" … (ids are input names on the website, people never see them). */
export function nextId(items, prefix) {
    const used = new Set(items.map(item => item.id ?? item.value));
    let n = items.length + 1;
    while (used.has(`${prefix}-${n}`)) {
        n++;
    }
    return `${prefix}-${n}`;
}

/** Starting point for a new form: name, email, message — the classic contact form. */
export function contactForm(language, texts) {
    return {
        name: texts.name,
        recipientEmail: texts.recipient,
        definition: {
            fields: [
                { id: 'name', type: 'text', label: { [language]: texts.fieldName }, required: true, maxLength: 200, autocomplete: 'name' },
                { id: 'email', type: 'email', label: { [language]: texts.fieldEmail }, required: true, autocomplete: 'email' },
                { id: 'message', type: 'textarea', label: { [language]: texts.fieldMessage }, required: true, maxLength: 5000 },
            ],
        },
    };
}
