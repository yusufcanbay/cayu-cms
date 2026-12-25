// @vitest-environment happy-dom
import { beforeAll, describe, expect, it, vi } from 'vitest';
import axios from '../../src/libs/axios.min.js';

vi.mock('../../src/App.js', () => ({ get: (key) => key }));

/*
 * A protected action (403 auth.confirmRequired) asks for the passkey once more: confirmed, the same request goes again;
 * cancelled, nothing happened — and the page must not report that as a mistake.
 */
let action;
let errorText;
const sent = [];
/** What was sent last, as it goes to the server. */
let lastRequest;

beforeAll(async () => {
    // the server: protected until the request comes confirmed; /broken fails anyway
    axios.defaults.adapter = async (config) => {
        sent.push(config.url);
        lastRequest = config;
        const fail = (status, code) => {
            const error = new Error(String(status));
            error.config = config;
            error.response = { status, data: { code }, config };
            throw error;
        };
        if (config.url === '/broken') {
            fail(400, 'users.nameMissing');
        }
        if (config.url === '/signed-out') {
            fail(401, null);
        }
        if (!config.cayuConfirmed) {
            fail(403, 'auth.confirmRequired');
        }
        return { data: 'done', status: 200, statusText: 'OK', headers: {}, config };
    };
    action = await import('../../src/shared/services/Action.js');
    ({ errorText } = await import('../../src/shared/utils/errorText.js'));
});

describe('passkey confirmation', () => {
    it('confirmedTheSameRequestGoesAgain', async () => {
        action.setConfirmHandler(() => true);
        sent.length = 0;
        const { data } = await action.post('/api/admin/users/u1/invite');
        expect(data).toBe('done');
        expect(sent).toEqual(['/api/admin/users/u1/invite', '/api/admin/users/u1/invite']);
    });

    it('cancelledIsNoMistakeToReport', async () => {
        action.setConfirmHandler(() => false);
        const error = await action.post('/api/admin/users/u1/invite').catch(err => err);
        expect(action.isCancelled(error)).toBe(true);
        expect(errorText(error)).toBeNull();
    });

    it('otherMistakesAreStillReported', async () => {
        action.setConfirmHandler(() => false);
        const error = await action.post('/broken').catch(err => err);
        expect(action.isCancelled(error)).toBe(false);
        expect(errorText(error)).toBe('errors.users.nameMissing');
    });
});

describe('uploading a file', () => {
    const form = new FormData();
    form.append('file', new File(['zip'], 'export.zip'));

    it('goesAsAFileAlsoAfterTheConfirmation', async () => {
        action.setConfirmHandler(() => true);
        const { data } = await action.upload('/api/admin/import/cayu', form);
        expect(data).toBe('done');
        expect(lastRequest.data).toBe(form);
        // the browser adds the type with the boundary itself
        expect(lastRequest.headers.getContentType() ?? '').not.toContain('json');
    });

    it('leadsToTheLoginWhenNobodyIsSignedInAnyMore', async () => {
        const askedToSignIn = vi.fn();
        window.addEventListener('cayu-unauthorized', askedToSignIn, { once: true });
        await action.upload('/signed-out', form).catch(() => {});
        expect(askedToSignIn).toHaveBeenCalledTimes(1);
    });
});
