import { AUTOCOMPLETE, FIELD_TYPE } from '../../../shared/contracts.js';
import { CONSENT_ID } from './FormModel.js';

/** How long a name and a message may be in the contact form a new form starts with (the server takes up to these). */
const NAME_MAX_LENGTH = 200;
const MESSAGE_MAX_LENGTH = 5000;

/** Starting point for a new form: name, email, message — the classic contact form. texts: its name, recipient and field labels. */
export function contactForm(language, texts) {
    return {
        name: texts.name,
        recipientEmail: texts.recipient,
        definition: {
            steps: [{ id: 's1', title: {}, fields: [
                { id: 'name', type: FIELD_TYPE.TEXT, label: { [language]: texts.fieldName }, required: true, maxLength: NAME_MAX_LENGTH,
                    autocomplete: AUTOCOMPLETE.NAME },
                { id: 'email', type: FIELD_TYPE.EMAIL, label: { [language]: texts.fieldEmail }, required: true, autocomplete: AUTOCOMPLETE.EMAIL },
                { id: 'message', type: FIELD_TYPE.TEXTAREA, label: { [language]: texts.fieldMessage }, required: true, maxLength: MESSAGE_MAX_LENGTH },
                { id: CONSENT_ID, type: FIELD_TYPE.CONSENT, label: {}, required: true },
            ] }],
        },
    };
}
