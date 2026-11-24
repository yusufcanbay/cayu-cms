import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { typedMail, warningsSavedMessage, withSecurity } from '../../../src/domains/settings/entity/MailDraft.js';
import mailReducer, { mailDraftChanged, passwordTyped } from '../../../src/domains/settings/entity/MailSlice.js';
import { openMail, saveMailServer, sendTestMail } from '../../../src/domains/settings/control/MailRequests.js';
import { chosenCountry, siteLanguages, typedCountry, zonesOfCountry } from '../../../src/domains/settings/entity/CountryDraft.js';
import countryReducer, { countryChosen, phoneChanged } from '../../../src/domains/settings/entity/CountrySlice.js';
import { openCountry, saveCountryDraft } from '../../../src/domains/settings/control/CountryRequests.js';
import healthReducer from '../../../src/domains/settings/entity/HealthSlice.js';
import { checkHealth } from '../../../src/domains/settings/control/HealthRequests.js';

const MAIL = { host: ' smtp.example.org ', port: '587', security: 'starttls', username: ' ', from: ' a@example.org ', source: 'admin', hasPassword: true };

describe('MailDraft', () => {
    it('keepsTheSavedPasswordWhenNoneIsTyped', () => {
        expect(typedMail(MAIL, '')).toEqual({ host: 'smtp.example.org', port: 587, security: 'starttls', username: null, from: 'a@example.org', password: null });
        expect(typedMail(MAIL, 'geheim').password).toBe('geheim');
    });

    it('changesThePortOnlyWhenItWasTheUsualOne', () => {
        expect(withSecurity(MAIL, 'tls')).toMatchObject({ security: 'tls', port: 465 });
        expect(withSecurity({ ...MAIL, port: 2525 }, 'tls')).toMatchObject({ security: 'tls', port: 2525 });
    });

    it('namesWhereWarningsGo', () => {
        expect(warningsSavedMessage({ to: 'b@example.org' })).toEqual({ key: 'settings.mail.warningsSaved', values: { to: 'b@example.org' } });
        expect(warningsSavedMessage({ to: '' }).key).toBe('settings.mail.warningsSavedDefault');
    });
});

describe('MailSlice', () => {
    const opened = mailReducer(undefined, openMail.fulfilled({ saved: MAIL, warnings: { to: '' } }, 'o1'));

    it('emptiesThePasswordAfterSavingAndSaysSo', () => {
        let state = mailReducer(opened, mailDraftChanged({ host: 'neu' }));
        state = mailReducer(state, passwordTyped('geheim'));
        expect(state).toMatchObject({ password: 'geheim', draft: { host: 'neu' }, saved: { host: MAIL.host } });
        state = mailReducer(state, saveMailServer.fulfilled({ ...MAIL, host: 'neu' }, 's1'));
        expect(state).toMatchObject({ password: '', busy: false, saved: { host: 'neu' }, message: { key: 'settings.mail.saved' } });
    });

    it('saysWhetherTheTestMailWentOutInTestMode', () => {
        const state = mailReducer(opened, sendTestMail.fulfilled({ testMode: true, to: 'c@example.org' }, 't1'));
        expect(state.message).toEqual({ key: 'settings.mail.testedInTestMode', values: { to: 'c@example.org' } });
        const failed = mailReducer(opened, sendTestMail.rejected(null, 't2', undefined, { fallbackKey: 'settings.mail.invalid' }));
        expect(failed).toMatchObject({ busy: false, error: { fallbackKey: 'settings.mail.invalid' } });
    });
});

const DE = { code: 'DE', phone: { countryCode: '+49', trunkPrefix: '0' }, addressOrder: 'POSTAL_CODE_FIRST', timeZone: 'Europe/Berlin' };
const CHOICES = [{ code: 'DE', suggestion: DE, timeZones: ['Europe/Berlin'] }, { code: 'AQ', timeZones: ['Antarctica/Troll', 'Antarctica/Casey'] }];

describe('CountryDraft', () => {
    it('takesTheSuggestionOrEmptyFieldsWithTheMainZone', () => {
        expect(chosenCountry(CHOICES, DE, 'DE')).toEqual({ draft: DE, noSuggestion: false });
        expect(chosenCountry(CHOICES, DE, 'AQ')).toMatchObject({ noSuggestion: true, draft: { code: 'AQ', timeZone: 'Antarctica/Troll', phone: { countryCode: '' } } });
        expect(chosenCountry(CHOICES, DE, 'XX').draft.timeZone).toBe('Europe/Berlin');
    });

    it('trimsThePhoneAndListsTheDefaultLanguageFirst', () => {
        expect(typedCountry({ ...DE, phone: { countryCode: ' +49 ', trunkPrefix: ' 0' } }).phone).toEqual({ countryCode: '+49', trunkPrefix: '0' });
        expect(zonesOfCountry(CHOICES, 'AQ')).toHaveLength(2);
        expect(siteLanguages({ defaultLanguage: 'en', languages: ['de', 'en'] })).toEqual(['en', 'de']);
    });
});

describe('CountrySlice', () => {
    it('changesTheDraftAndNamesTheSavedCountry', () => {
        let state = countryReducer(undefined, openCountry.fulfilled({ country: DE, choices: CHOICES, timeZones: [], languages: ['de'] }, 'o1'));
        state = countryReducer(state, countryChosen('AQ'));
        expect(state).toMatchObject({ noSuggestion: true, draft: { code: 'AQ' } });
        state = countryReducer(state, phoneChanged({ countryCode: '+672' }));
        expect(state.draft.phone.countryCode).toBe('+672');
        state = countryReducer(state, saveCountryDraft.fulfilled({ ...DE, code: 'AQ' }, 's1'));
        expect(state).toMatchObject({ busy: false, savedCode: 'AQ', noSuggestion: false });
    });
});

describe('HealthSlice', () => {
    it('keepsTheLastAnswerWhileCheckingAndTakesOnlyTheNewest', () => {
        let state = healthReducer(undefined, checkHealth.pending('a'));
        state = healthReducer(state, checkHealth.fulfilled({ up: true, parts: [] }, 'a'));
        state = healthReducer(state, checkHealth.pending('b'));
        expect(state).toMatchObject({ checking: true, health: { up: true } });
        state = healthReducer(state, checkHealth.pending('c'));
        state = healthReducer(state, checkHealth.fulfilled({ up: false, parts: [] }, 'b'));
        expect(state.health.up).toBe(true);
        state = healthReducer(state, checkHealth.rejected(null, 'c', undefined, { fallbackKey: 'errors.generic' }));
        expect(state).toMatchObject({ checking: false, error: { fallbackKey: 'errors.generic' }, health: { up: true } });
    });
});
