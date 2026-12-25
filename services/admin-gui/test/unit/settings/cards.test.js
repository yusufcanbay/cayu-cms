import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { passwordKept, passwordMissing, typedMail, warningsSavedMessage, withSecurity } from '../../../src/domains/settings/entity/MailDraft.js';
import mailReducer, { mailDraftChanged, passwordTyped } from '../../../src/domains/settings/entity/MailSlice.js';
import { openMail, saveMailServer, sendTestMail } from '../../../src/domains/settings/control/MailRequests.js';
import { chosenCountry, siteLanguages, typedCountry, zonesOfCountry } from '../../../src/domains/settings/entity/CountryDraft.js';
import countryReducer, { countryChosen, phoneChanged } from '../../../src/domains/settings/entity/CountrySlice.js';
import { openCountry, saveCountryDraft } from '../../../src/domains/settings/control/CountryRequests.js';
import healthReducer from '../../../src/domains/settings/entity/HealthSlice.js';
import { checkHealth } from '../../../src/domains/settings/control/HealthRequests.js';

/** The usual ports (RFC 6409: submission with STARTTLS, RFC 8314: implicit TLS) and one of a provider's own (Mailtrap). */
const STARTTLS_PORT = 587;
const TLS_PORT = 465;
const OWN_PORT = 2525;

const MAIL = { host: ' smtp.example.org ', port: String(STARTTLS_PORT), security: 'starttls', username: ' ', from: ' a@example.org ', source: 'admin', hasPassword: true };

describe('MailDraft', () => {
    it('keepsTheSavedPasswordWhenNoneIsTyped', () => {
        expect(typedMail(MAIL, '')).toEqual({ host: 'smtp.example.org', port: STARTTLS_PORT, security: 'starttls', username: null, from: 'a@example.org', password: null });
        expect(typedMail(MAIL, 'geheim').password).toBe('geheim');
    });

    it('keepsTheSavedPasswordOnlyForTheSameServer', () => {
        expect(passwordKept(MAIL, MAIL)).toBe(true);
        // written differently, the same server; the port of the field is a text, the saved one a number
        expect(passwordKept({ ...MAIL, host: 'SMTP.Example.org' }, { ...MAIL, port: STARTTLS_PORT })).toBe(true);
        expect(passwordKept({ ...MAIL, host: 'smtp.example.net' }, MAIL)).toBe(false);
        expect(passwordKept(withSecurity(MAIL, 'tls'), MAIL)).toBe(false);
        expect(passwordKept(MAIL, { ...MAIL, hasPassword: false })).toBe(false);
    });

    it('asksForThePasswordAgainWhenTheSavedOneWouldBeLost', () => {
        const otherServer = { ...MAIL, host: 'smtp.example.net', username: 'a@example.org' };
        expect(passwordMissing(otherServer, MAIL)).toBe(true);
        expect(passwordMissing({ ...otherServer, host: MAIL.host }, MAIL)).toBe(false);
        // a server without a user name needs no password, and none was saved that could be lost
        expect(passwordMissing({ ...otherServer, username: ' ' }, MAIL)).toBe(false);
        expect(passwordMissing(otherServer, { ...MAIL, hasPassword: false })).toBe(false);
    });

    it('changesThePortOnlyWhenItWasTheUsualOne', () => {
        expect(withSecurity(MAIL, 'tls')).toMatchObject({ security: 'tls', port: TLS_PORT });
        expect(withSecurity({ ...MAIL, port: OWN_PORT }, 'tls')).toMatchObject({ security: 'tls', port: OWN_PORT });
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

/** Calling code of the Australian Antarctic Territory (ITU-T E.164): a country CaYu has no suggestion for. */
const ANTARCTICA_CALLING = '+672';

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
        expect(zonesOfCountry(CHOICES, 'AQ')).toEqual(['Antarctica/Troll', 'Antarctica/Casey']);
        expect(siteLanguages({ defaultLanguage: 'en', languages: ['de', 'en'] })).toEqual(['en', 'de']);
    });
});

describe('CountrySlice', () => {
    it('changesTheDraftAndNamesTheSavedCountry', () => {
        let state = countryReducer(undefined, openCountry.fulfilled({ country: DE, choices: CHOICES, timeZones: [], languages: ['de'] }, 'o1'));
        state = countryReducer(state, countryChosen('AQ'));
        expect(state).toMatchObject({ noSuggestion: true, draft: { code: 'AQ' } });
        state = countryReducer(state, phoneChanged({ countryCode: ANTARCTICA_CALLING }));
        expect(state.draft.phone.countryCode).toBe(ANTARCTICA_CALLING);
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
