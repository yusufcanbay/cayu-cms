import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { contactForm } from '../../../src/domains/forms/entity/ContactForm.js';
import { selectForms } from '../../../src/domains/forms/entity/FormsSlice.js';
import { createContactForm, openForms } from '../../../src/domains/forms/control/FormsRequests.js';

/** Spam the server held off for the first form. */
const HELD_OFF = 3;

const TEXTS = { name: 'Kontakt', recipient: 'praxis@example.org', fieldName: 'Name', fieldEmail: 'E-Mail', fieldMessage: 'Nachricht' };
const FORMS = [{ id: 'f1', name: 'Kontakt' }, { id: 'f2', name: 'Termin' }];

describe('ContactForm', () => {
    it('startsWithNameEmailMessageAndTheConsentInTheDefaultLanguage', () => {
        const form = contactForm('en', TEXTS);
        expect(form).toMatchObject({ name: 'Kontakt', recipientEmail: 'praxis@example.org' });
        const fields = form.definition.steps[0].fields;
        expect(fields.map(field => [field.id, field.label.en, field.required])).toEqual([['name', 'Name', true], ['email', 'E-Mail', true],
            ['message', 'Nachricht', true], ['consent', undefined, true]]);
    });
});

describe('FormsRequests', () => {
    beforeEach(() => {
        apiGet.mockReset();
        post.mockReset();
    });

    it('showsTheListAlsoWhenTheSpamCountFails', async () => {
        apiGet.mockImplementation(async (url) => {
            if (url.endsWith('/blocked')) {
                throw new Error('down');
            }
            return { data: FORMS };
        });
        await store.dispatch(openForms());
        expect(selectForms(store.getState().forms)).toEqual(FORMS);
        expect(store.getState().forms).toMatchObject({ loading: false, blocked: {}, error: null });

        apiGet.mockImplementation(async (url) => ({ data: url.endsWith('/blocked') ? { f1: HELD_OFF } : FORMS }));
        await store.dispatch(openForms());
        expect(store.getState().forms.blocked).toEqual({ f1: HELD_OFF });
    });

    it('createsTheContactFormOrSaysTheRecipientIsRefused', async () => {
        apiGet.mockResolvedValue({ data: { defaultLanguage: 'de' } });
        post.mockResolvedValueOnce({ data: { id: 'new' } });
        const created = await store.dispatch(createContactForm(TEXTS));
        expect(created.payload).toBe('new');
        expect(post).toHaveBeenCalledWith('/api/admin/forms', contactForm('de', TEXTS));

        await store.dispatch(openForms());
        post.mockRejectedValueOnce(new Error('400'));
        await store.dispatch(createContactForm(TEXTS));
        expect(store.getState().forms).toMatchObject({ creating: false, error: { fallbackKey: 'forms.recipientInvalid' } });
    });

    it('aDoubleClickMakesOneForm', async () => {
        await store.dispatch(openForms());
        apiGet.mockResolvedValue({ data: { defaultLanguage: 'de' } });
        post.mockResolvedValue({ data: { id: 'new' } });
        await Promise.all([store.dispatch(createContactForm(TEXTS)), store.dispatch(createContactForm(TEXTS))]);
        // the second click may also come once the form is there and its page is about to open
        await store.dispatch(createContactForm(TEXTS));
        expect(post).toHaveBeenCalledTimes(1);

        // back in the list: another one can be made
        await store.dispatch(openForms());
        await store.dispatch(createContactForm(TEXTS));
        expect(post).toHaveBeenCalledTimes(2);
    });
});
