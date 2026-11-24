import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn() }));

import { get as apiGet } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { opened, viewChanged } from '../../../src/domains/audit/entity/AuditSlice.js';
import { countAudit, loadAuditPage } from '../../../src/domains/audit/control/AuditRequests.js';
import { auditPerson, auditQuery, auditSubject } from '../../../src/domains/audit/entity/AuditEvents.js';
import { changeAuditView, openAudit } from '../../../src/domains/audit/control/AuditControl.js';

/** Like lit-translate: known keys as "text(key)", unknown ones as [key]. */
const translate = (key) => {
    if (key.startsWith('audit.types.UNKNOWN')) {
        return `[${key}]`;
    }
    return `text(${key})`;
};

describe('AuditSlice', () => {
    it('startsAnotherFilterOnTheFirstPageButKeepsAChosenPage', () => {
        let state = reducer(undefined, viewChanged({ page: 3 }));
        expect(state.page).toBe(3);
        state = reducer(state, viewChanged({ type: 'Page' }));
        expect(state).toMatchObject({ page: 0, type: 'Page' });
    });

    it('keepsTheNumberWhileOnlyThePageLoadsAndKeepsAnErrorKey', () => {
        let state = reducer(undefined, countAudit.pending('c1'));
        state = reducer(state, countAudit.fulfilled(7, 'c1'));
        state = reducer(state, loadAuditPage.pending('p1'));
        expect(state).toMatchObject({ loading: true, counting: false, total: 7, error: null });
        state = reducer(state, loadAuditPage.rejected(new Error('down'), 'p1'));
        expect(state).toMatchObject({ loading: false, error: 'errors.load' });
        state = reducer(state, countAudit.pending('c2'));
        state = reducer(state, countAudit.rejected(new Error('down'), 'c2'));
        expect(state).toMatchObject({ counting: false, error: 'errors.load' });
        state = reducer(state, loadAuditPage.pending('p2'));
        state = reducer(state, loadAuditPage.fulfilled([{ id: 1 }], 'p2'));
        expect(state.events).toEqual([{ id: 1 }]);
    });

    it('takesOnlyTheAnswerOfTheNewestRequest', () => {
        let state = reducer(undefined, loadAuditPage.pending('old'));
        state = reducer(state, loadAuditPage.pending('new'));
        state = reducer(state, loadAuditPage.fulfilled([{ id: 'old' }], 'old'));
        expect(state).toMatchObject({ loading: true, events: [] });
        state = reducer(state, loadAuditPage.rejected(new Error('aborted'), 'old'));
        expect(state).toMatchObject({ loading: true, error: null });
        state = reducer(state, loadAuditPage.fulfilled([{ id: 'new' }], 'new'));
        expect(state).toMatchObject({ loading: false, events: [{ id: 'new' }] });
    });

    it('forgetsTheFiltersWhenOpenedAgain', () => {
        const state = reducer(reducer(undefined, viewChanged({ q: 'Kontakt', size: 50 })), opened());
        expect(state).toMatchObject({ q: '', size: 20, page: 0, events: [] });
    });
});

describe('AuditEvents', () => {
    it('buildsTheQueryWithOnlyTheChosenFilters', () => {
        const { filters, query } = auditQuery({ q: 'a b', type: '', action: 'DELETE', sort: 'time', dir: 'desc', page: 2, size: 20 });
        expect(filters.toString()).toBe('q=a+b&action=DELETE');
        expect(query.toString()).toBe('q=a+b&action=DELETE&sort=time&dir=desc&page=2&size=20');
    });

    it('namesTheSubjectByKindAndNameOrByItsOwnName', () => {
        expect(auditSubject({ entityType: 'Page', label: 'Kontakt', entityId: 'x' }, translate)).toBe('text(audit.types.Page) „Kontakt“');
        expect(auditSubject({ entityType: 'UNKNOWN_KIND', entityId: 'x' }, translate)).toBe('UNKNOWN_KIND „x“');
        expect(auditSubject({ entityType: 'Menu', entityId: 'main' }, translate)).toBe('text(audit.names.main)');
        expect(auditSubject({ entityType: 'SiteSetting', entityId: 'name' }, translate)).toBe('text(audit.names.name)');
    });

    it('namesThePersonOrSaysWhyThereIsNone', () => {
        expect(auditPerson({ userName: 'Ada' }, translate)).toBe('Ada');
        expect(auditPerson({ userId: 'u1' }, translate)).toBe('text(audit.removedPerson)');
        expect(auditPerson({}, translate)).toBe('text(audit.system)');
    });
});

describe('AuditControl', () => {
    beforeEach(() => {
        apiGet.mockReset();
    });

    it('loadsThePageAndTheNumberIntoTheStore', async () => {
        apiGet.mockImplementation(async (url) => {
            if (url.includes('/count')) {
                return { data: 42 };
            }
            return { data: [{ id: 'e1' }] };
        });
        await openAudit();
        await vi.waitFor(() => expect(store.getState().audit.counting).toBe(false));
        expect(store.getState().audit).toMatchObject({ loading: false, events: [{ id: 'e1' }], total: 42, error: null });
        expect(apiGet).toHaveBeenCalledWith('/api/admin/audit?q=&sort=time&dir=desc&page=0&size=20', expect.anything());
        expect(apiGet).toHaveBeenCalledWith('/api/admin/audit/count?q=', expect.anything());
    });

    it('dropsTheAnswerOfAnOlderRequest', async () => {
        let answerFirst;
        apiGet.mockImplementationOnce(() => new Promise(resolve => { answerFirst = resolve; }));
        apiGet.mockResolvedValue({ data: [{ id: 'new' }] });
        const first = changeAuditView({ page: 1 }, false);
        await changeAuditView({ page: 2 }, false);
        answerFirst({ data: [{ id: 'old' }] });
        await first;
        expect(store.getState().audit).toMatchObject({ page: 2, events: [{ id: 'new' }] });
    });

    it('showsTheLoadErrorWhenTheServerFails', async () => {
        apiGet.mockRejectedValue(new Error('down'));
        await openAudit();
        await vi.waitFor(() => expect(store.getState().audit.counting).toBe(false));
        expect(store.getState().audit.error).toBe('errors.load');
    });
});
