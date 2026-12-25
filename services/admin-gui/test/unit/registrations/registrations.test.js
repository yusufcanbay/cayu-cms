import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.code ?? null, details: {}, cancelled: false, fallbackKey }) }));
vi.mock('../../../src/domains/settings/control/SettingsControl.js', () => ({ loadSite: vi.fn(() => Promise.resolve({})) }));

import { get as apiGet, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { csvName, isFull, mostTaken, titleIn, toCsv, waitingPlaces } from '../../../src/domains/registrations/entity/RegistrationModel.js';
import reducer, { registrationsOpened } from '../../../src/domains/registrations/entity/RegistrationsSlice.js';
import { loadRegistrationDetails, loadRegistrations, removeRegistration } from '../../../src/domains/registrations/control/RegistrationsRequests.js';

/** Two places a day; the second day full. */
const PLACES = 2;
const COURSE = { eventId: 'e1', titles: { de: 'Kurs' }, startDate: '2030-05-04', endDate: '2030-05-11', places: PLACES, confirmed: 2, pending: 1,
    days: [{ day: '2030-05-04', taken: 1 }, { day: '2030-05-11', taken: PLACES }] };
const PEOPLE = { event: COURSE, registrations: [
    { id: 'r1', name: 'Anna "die Erste"', email: 'anna@example.org', persons: 1, days: [], status: 'CONFIRMED', dateCreated: '2030-05-01T10:00:00Z' },
    { id: 'r2', name: '=HYPERLINK("x")', email: 'b@example.org', persons: 1, days: ['2030-05-11'], status: 'PENDING', dateCreated: '2030-05-02T10:00:00Z' },
] };
const TEXTS = { header: ['Name', 'E-Mail', 'Personen', 'Tage', 'Stand', 'Am'], allDays: 'alle Tage', states: { PENDING: 'wartet', CONFIRMED: 'bestätigt' },
    day: (day) => `Tag ${day}`, time: (time) => time.slice(0, 10) };

describe('RegistrationModel', () => {
    it('tellsHowFullADateIs', () => {
        expect(mostTaken(COURSE)).toBe(PLACES);
        expect(isFull(COURSE)).toBe(false);
        expect(isFull({ ...COURSE, days: [{ day: '2030-05-11', taken: PLACES }] })).toBe(true);
        expect(isFull({ ...COURSE, days: [] })).toBe(false);
        expect(titleIn(COURSE, 'en')).toBe('Kurs');
        expect(csvName('anmeldungen', COURSE)).toBe('anmeldungen-2030-05-04.csv');
    });

    it('writesACsvASpreadsheetOpensSafely', () => {
        const lines = toCsv(PEOPLE, TEXTS).split('\r\n');
        expect(lines[0]).toBe('﻿"Name";"E-Mail";"Personen";"Tage";"Stand";"Am"');
        // quotes doubled; every day of the series; a formula made plain text
        expect(lines[1]).toBe('"Anna ""die Erste""";"anna@example.org";"1";"alle Tage";"bestätigt";"2030-05-01"');
        expect(lines[2]).toBe('"\'=HYPERLINK(""x"")";"b@example.org";"1";"Tag 2030-05-11";"wartet";"2030-05-02"');
    });

    it('countsThePlacesOnTheWaitingListInTheOrderTheyCame', () => {
        const entries = [
            { id: 'c', status: 'WAITING', dateCreated: '2030-05-03T10:00:00Z' },
            { id: 'a', status: 'CONFIRMED', dateCreated: '2030-05-01T10:00:00Z' },
            { id: 'b', status: 'WAITING', dateCreated: '2030-05-02T10:00:00Z' },
            // the same moment: the id decides, as on the server
            { id: 'd', status: 'WAITING', dateCreated: '2030-05-03T10:00:00Z' },
        ];
        expect(waitingPlaces(entries, 'WAITING')).toEqual({ b: 1, c: 2, d: 3 });
    });
});

describe('RegistrationsSlice', () => {
    it('keepsOnlyTheAnswerForTheDateStillOpen', () => {
        let state = reducer(reducer(undefined, loadRegistrations.pending('l1')), loadRegistrations.fulfilled([COURSE], 'l1'));
        expect(state).toMatchObject({ loading: false, list: [COURSE] });
        state = reducer(state, registrationsOpened('e1'));
        state = reducer(state, loadRegistrationDetails.pending('d1', 'e1'));
        expect(state.loadingDetails).toBe(true);
        state = reducer(state, loadRegistrationDetails.fulfilled({ ...PEOPLE, event: { ...COURSE, eventId: 'other' } }, 'd0', 'other'));
        expect(state.details).toBeNull();
        state = reducer(state, loadRegistrationDetails.fulfilled(PEOPLE, 'd1', 'e1'));
        expect(state.details).toEqual(PEOPLE);
        state = reducer(state, removeRegistration.fulfilled({ name: 'Anna' }, 'r', {}));
        expect(state.message).toEqual({ key: 'registrations.removed', values: { name: 'Anna' } });
        state = reducer(state, removeRegistration.rejected(null, 'r', {}, { code: 'x' }));
        expect(state.error).toEqual({ code: 'x' });
        state = reducer(state, loadRegistrationDetails.pending('d2', 'e1'));
        state = reducer(state, loadRegistrationDetails.rejected(null, 'd2', 'e1', { code: 'y' }));
        expect(state).toMatchObject({ loadingDetails: false, error: { code: 'y' } });
        state = reducer(state, registrationsOpened(null));
        expect(state).toMatchObject({ openId: null, details: null });
        state = reducer(state, loadRegistrations.pending('l2'));
        state = reducer(state, loadRegistrations.rejected(null, 'l2', undefined, { code: 'z' }));
        expect(state).toMatchObject({ loading: false, error: { code: 'z' } });
    });

    it('asksTheServer', async () => {
        apiGet.mockResolvedValueOnce({ data: [COURSE] });
        await store.dispatch(loadRegistrations());
        expect(store.getState().registrations.list).toEqual([COURSE]);
        store.dispatch(registrationsOpened('e1'));
        apiGet.mockResolvedValueOnce({ data: PEOPLE });
        await store.dispatch(loadRegistrationDetails('e1'));
        expect(store.getState().registrations.details).toEqual(PEOPLE);
        remove.mockResolvedValueOnce({});
        apiGet.mockResolvedValue({ data: PEOPLE });
        await store.dispatch(removeRegistration({ eventId: 'e1', id: 'r2', name: 'B' }));
        expect(remove).toHaveBeenCalledWith('/api/admin/registrations/e1/r2');
        apiGet.mockRejectedValueOnce({ code: 'down' });
        await store.dispatch(loadRegistrations());
        expect(store.getState().registrations.error).toMatchObject({ code: 'down' });
        apiGet.mockRejectedValueOnce({ code: 'gone' });
        await store.dispatch(loadRegistrationDetails('e1'));
        remove.mockRejectedValueOnce({ code: 'no' });
        await store.dispatch(removeRegistration({ eventId: 'e1', id: 'r2', name: 'B' }));
        expect(store.getState().registrations.error).toMatchObject({ code: 'no' });
    });
});
