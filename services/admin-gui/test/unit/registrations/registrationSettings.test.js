import { describe, expect, it } from 'vitest';
import reducer, { registrationSettingChanged, registrationSettingsBody, registrationSettingsDraft } from '../../../src/domains/registrations/entity/RegistrationSettingsSlice.js';
import { openRegistrationSettings, saveRegistrationSettings } from '../../../src/domains/registrations/control/RegistrationSettingsRequests.js';

/** A time to keep other than the default of 30 days: shows it is taken over, not filled in. */
const KEEP_DAYS = 14;
const PAGE = '6f1c0d9e-0000-4000-8000-000000000001';

describe('registration settings', () => {
    it('makes a draft without nulls — the fields show nothing for no address and no page', () => {
        expect(registrationSettingsDraft({ keepDays: KEEP_DAYS, notifyEmail: null, adminsOnly: false, privacyPage: null }))
            .toEqual({ keepDays: String(KEEP_DAYS), notifyEmail: '', adminsOnly: false, privacyPage: '' });
    });

    it('sends the days as a number and a blank address or no page as null', () => {
        expect(registrationSettingsBody({ keepDays: String(KEEP_DAYS), notifyEmail: '  ', adminsOnly: true, privacyPage: '' }))
            .toEqual({ keepDays: KEEP_DAYS, notifyEmail: null, adminsOnly: true, privacyPage: null });
        expect(registrationSettingsBody({ keepDays: String(KEEP_DAYS), notifyEmail: ' info@example.org ', adminsOnly: false, privacyPage: PAGE }))
            .toEqual({ keepDays: KEEP_DAYS, notifyEmail: 'info@example.org', adminsOnly: false, privacyPage: PAGE });
    });

    it('loads, changes a field and says when it is saved', () => {
        const payload = { keepDays: KEEP_DAYS, notifyEmail: null, adminsOnly: false, privacyPage: null };
        let state = reducer(undefined, openRegistrationSettings.fulfilled(payload));
        expect(state.loading).toBe(false);
        state = reducer(state, registrationSettingChanged({ name: 'privacyPage', value: PAGE }));
        expect(state.draft.privacyPage).toBe(PAGE);
        state = reducer(state, saveRegistrationSettings.pending());
        expect(state.saving).toBe(true);
        state = reducer(state, saveRegistrationSettings.fulfilled({ ...payload, privacyPage: PAGE }));
        expect(state.message).toBe('settings.registration.saved');
        expect(state.draft.privacyPage).toBe(PAGE);
        state = reducer(state, saveRegistrationSettings.rejected(null, '', undefined, { code: 'registration.email' }));
        expect(state.error).toEqual({ code: 'registration.email' });
    });

    it('keeps the error when loading fails', () => {
        const state = reducer(undefined, openRegistrationSettings.rejected(null, '', undefined, { code: 'x' }));
        expect(state.loading).toBe(false);
        expect(state.error).toEqual({ code: 'x' });
    });
});
