import { get, post, put, remove } from '../../../shared/services/Action.js';

export const loadForms  = ()         => get('/api/admin/forms').then(response => response.data);
/** Spam held off in the last 30 days, per form id. */
export const loadBlocked = ()        => get('/api/admin/forms/blocked').then(response => response.data);
export const loadForm   = (id)       => get(`/api/admin/forms/${id}`).then(response => response.data);
export const createForm = (form)     => post('/api/admin/forms', form).then(response => response.data);
export const saveForm   = (id, form) => put(`/api/admin/forms/${id}`, form).then(response => response.data);
export const deleteForm = (id)       => remove(`/api/admin/forms/${id}`);

/** Where the answers go: by mail, or as signed JSON to an endpoint (webhook). */
export const loadDelivery      = (id)           => get(`/api/admin/forms/${id}/delivery`).then(response => response.data);
export const saveDelivery      = (id, delivery) => put(`/api/admin/forms/${id}/delivery`, delivery).then(response => response.data);
export const newDeliverySecret = (id)           => post(`/api/admin/forms/${id}/delivery/secret`).then(response => response.data);
export const testDelivery      = (id)           => post(`/api/admin/forms/${id}/delivery/test`).then(response => response.data);

export const AUTOCOMPLETE = ['name', 'given-name', 'family-name', 'email', 'tel', 'street-address', 'postal-code',
    'address-level2', 'organization', 'bday'];

/** Starting point for a new form: name, email, message — the classic contact form. */
export function contactForm(language, texts) {
    return {
        name: texts.name,
        recipientEmail: texts.recipient,
        definition: {
            steps: [{ id: 's1', title: {}, fields: [
                { id: 'name', type: 'text', label: { [language]: texts.fieldName }, required: true, maxLength: 200, autocomplete: 'name' },
                { id: 'email', type: 'email', label: { [language]: texts.fieldEmail }, required: true, autocomplete: 'email' },
                { id: 'message', type: 'textarea', label: { [language]: texts.fieldMessage }, required: true, maxLength: 5000 },
            ] }],
        },
    };
}

/** More targets of a form besides its own — a page chooses one at its form block. */
export const loadTargets     = (id)                 => get(`/api/admin/forms/${id}/targets`).then(response => response.data);
export const createTarget    = (id, target)         => post(`/api/admin/forms/${id}/targets`, target).then(response => response.data);
export const saveTarget      = (id, targetId, data) => put(`/api/admin/forms/${id}/targets/${targetId}`, data).then(response => response.data);
export const deleteTarget    = (id, targetId)       => remove(`/api/admin/forms/${id}/targets/${targetId}`);
export const newTargetSecret = (id, targetId)       => post(`/api/admin/forms/${id}/targets/${targetId}/secret`).then(response => response.data);
export const testTarget      = (id, targetId)       => post(`/api/admin/forms/${id}/targets/${targetId}/test`).then(response => response.data);
