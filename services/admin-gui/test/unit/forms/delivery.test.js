import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { authBody, deliveryBody, deliveryChanged, deliveryDraft, kindOf, targetBody, targetChanged, targetDraft }
    from '../../../src/domains/forms/entity/Delivery.js';
import { deliveryDraftChanged, deliveryKindChosen, deliverySecretCopied } from '../../../src/domains/forms/entity/FormDeliverySlice.js';
import { NEW_TARGET, selectTargets, targetAddCancelled, targetAddStarted, targetDraftChanged }
    from '../../../src/domains/forms/entity/FormTargetsSlice.js';
import { addTarget, applyDelivery, applyTarget, openDelivery, openTargets, removeTarget, renewDeliverySecret, renewTargetSecret, tryDelivery,
    tryTarget } from '../../../src/domains/forms/control/DeliveryRequests.js';

const ENDPOINT = 'https://example.org/hook';
const BY_MAIL = { webhookUrl: null, auth: { kind: 'none' }, secret: null, allowsPrivate: false };
const BY_WEBHOOK = { webhookUrl: ENDPOINT, auth: { kind: 'bearer', secretSet: true }, secret: 'key-1', allowsPrivate: false };
const NORTH = { id: 't1', name: 'Praxis Nord', recipientEmail: 'nord@example.org', webhookUrl: null, auth: { kind: 'none' } };

/** The status the endpoint answers a test with. */
const ACCEPTED = 202;

const answer = (data) => Promise.resolve({ data });

describe('Delivery', () => {
    it('sendsTheSecretOnlyWhenTyped', () => {
        expect(authBody(null)).toEqual({ kind: 'none' });
        expect(authBody({ kind: 'none', secret: 'x' })).toEqual({ kind: 'none' });
        expect(authBody({ kind: 'header', headerName: 'X-API-Key', username: '', secret: '' }))
            .toEqual({ kind: 'header', headerName: 'X-API-Key', username: null, secret: null });
    });

    it('startsTheDraftFromWhatIsSavedWithoutTheSecret', () => {
        expect(kindOf(ENDPOINT)).toBe('webhook');
        expect(kindOf(null)).toBe('mail');
        expect(deliveryDraft(BY_WEBHOOK)).toEqual({ kind: 'webhook', url: ENDPOINT, auth: { kind: 'bearer', secretSet: true, secret: '' } });
    });

    it('sendsTheEndpointOnlyByWebhookAndSeesWhatChanged', () => {
        const draft = deliveryDraft(BY_WEBHOOK);
        expect(deliveryChanged(draft, BY_WEBHOOK)).toBe(false);
        expect(deliveryChanged({ ...draft, url: ` ${ENDPOINT}/neu ` }, BY_WEBHOOK)).toBe(true);
        expect(deliveryChanged({ ...draft, kind: 'mail' }, BY_WEBHOOK)).toBe(false);
        expect(deliveryBody({ ...draft, kind: 'mail' }).webhookUrl).toBeNull();
    });

    it('sendsATargetWithoutSignInByMail', () => {
        const draft = { ...targetDraft(NORTH), name: ' Praxis Nord ', webhookUrl: ENDPOINT };
        expect(targetBody(draft)).toEqual({ name: 'Praxis Nord', recipientEmail: NORTH.recipientEmail, webhookUrl: null, auth: { kind: 'none' } });
        expect(targetChanged(draft, NORTH)).toBe(false);
        expect(targetChanged({ ...draft, kind: 'webhook' }, NORTH)).toBe(true);
        expect(targetDraft(null)).toMatchObject({ name: '', kind: 'mail' });
    });
});

describe('FormDelivery', () => {
    beforeEach(async () => {
        vi.clearAllMocks();
        apiGet.mockReturnValueOnce(answer(BY_MAIL));
        await store.dispatch(openDelivery('f1'));
    });

    const delivery = () => store.getState().formDelivery;

    it('appliesAnEndpointTestsItAndRenewsItsKey', async () => {
        store.dispatch(deliveryKindChosen('webhook'));
        store.dispatch(deliveryDraftChanged({ key: 'url', value: ` ${ENDPOINT} ` }));
        put.mockReturnValueOnce(answer(BY_WEBHOOK));
        await store.dispatch(applyDelivery());
        expect(put).toHaveBeenCalledWith('/api/admin/forms/f1/delivery', { webhookUrl: ENDPOINT, auth: { kind: 'none' } });
        expect(delivery()).toMatchObject({ busy: false, saved: BY_WEBHOOK, message: { key: 'forms.delivery.savedWebhook' } });

        post.mockReturnValueOnce(answer({ status: ACCEPTED }));
        await store.dispatch(tryDelivery());
        expect(delivery().message).toEqual({ key: 'forms.delivery.tested', values: { status: ACCEPTED } });

        post.mockReturnValueOnce(answer({ ...BY_WEBHOOK, secret: 'key-2' }));
        await store.dispatch(renewDeliverySecret());
        expect(delivery().saved.secret).toBe('key-2');

        store.dispatch(deliverySecretCopied());
        expect(delivery().message.key).toBe('forms.delivery.copied');
    });

    it('keepsTheEndpointTypedWhileTheLastOneIsBeingApplied', async () => {
        store.dispatch(deliveryKindChosen('webhook'));
        store.dispatch(deliveryDraftChanged({ key: 'url', value: ENDPOINT }));
        put.mockReturnValueOnce(answer(BY_WEBHOOK));
        const applying = store.dispatch(applyDelivery());
        store.dispatch(deliveryDraftChanged({ key: 'url', value: `${ENDPOINT}/neu` }));
        await applying;
        expect(delivery()).toMatchObject({ busy: false, saved: BY_WEBHOOK, draft: { url: `${ENDPOINT}/neu` } });
    });

    it('keepsTheDraftWhenTheServerRefuses', async () => {
        store.dispatch(deliveryKindChosen('webhook'));
        store.dispatch(deliveryDraftChanged({ key: 'url', value: 'http://intern' }));
        put.mockReturnValueOnce(Promise.reject(new Error('refused')));
        await store.dispatch(applyDelivery());
        expect(delivery()).toMatchObject({ busy: false, draft: { url: 'http://intern' }, error: { fallbackKey: 'errors.generic' } });
    });
});

describe('FormTargets', () => {
    beforeEach(async () => {
        vi.clearAllMocks();
        apiGet.mockReturnValueOnce(answer([NORTH]));
        await store.dispatch(openTargets('f1'));
    });

    const targets = () => store.getState().formTargets;

    it('addsATargetOrCancels', async () => {
        store.dispatch(targetAddStarted());
        store.dispatch(targetAddCancelled());
        expect(targets().drafts[NEW_TARGET]).toBeUndefined();

        store.dispatch(targetAddStarted());
        store.dispatch(targetDraftChanged({ key: NEW_TARGET, field: 'name', value: 'Praxisflow' }));
        store.dispatch(targetDraftChanged({ key: NEW_TARGET, field: 'recipientEmail', value: 'flow@example.org' }));
        const created = { ...NORTH, id: 't2', name: 'Praxisflow', recipientEmail: 'flow@example.org' };
        post.mockReturnValueOnce(answer(created));
        await store.dispatch(addTarget());
        expect(post.mock.calls[0][1]).toMatchObject({ name: 'Praxisflow', recipientEmail: 'flow@example.org' });
        expect(selectTargets(targets()).map(target => target.id)).toEqual(['t1', 't2']);
        expect(targets()).toMatchObject({ busy: null, message: { key: 'forms.targets.created', values: { name: 'Praxisflow' } } });
        expect(targets().drafts[NEW_TARGET]).toBeUndefined();
    });

    it('savesTestsRenewsAndDeletesATarget', async () => {
        store.dispatch(targetDraftChanged({ key: 't1', field: 'name', value: 'Praxis Süd' }));
        put.mockReturnValueOnce(answer({ ...NORTH, name: 'Praxis Süd' }));
        await store.dispatch(applyTarget({ id: 't1' }));
        expect(targets().entities.t1.name).toBe('Praxis Süd');
        expect(targets().drafts.t1.name).toBe('Praxis Süd');

        post.mockReturnValueOnce(answer({ status: ACCEPTED }));
        await store.dispatch(tryTarget({ id: 't1' }));
        expect(targets().message.values.status).toBe(ACCEPTED);

        post.mockReturnValueOnce(answer({ ...NORTH, secret: 'key-3' }));
        await store.dispatch(renewTargetSecret({ id: 't1' }));
        expect(targets().entities.t1.secret).toBe('key-3');

        remove.mockReturnValueOnce(answer(null));
        await store.dispatch(removeTarget({ id: 't1', name: 'Praxis Süd' }));
        expect(selectTargets(targets())).toEqual([]);
        expect(targets().message).toEqual({ key: 'forms.targets.deleted', values: { name: 'Praxis Süd' } });
    });

    it('keepsWhatIsTypedWhileATargetIsBeingSaved', async () => {
        store.dispatch(targetDraftChanged({ key: 't1', field: 'name', value: 'Praxis Süd' }));
        put.mockReturnValueOnce(answer({ ...NORTH, name: 'Praxis Süd' }));
        const saving = store.dispatch(applyTarget({ id: 't1' }));
        store.dispatch(targetDraftChanged({ key: 't1', field: 'name', value: 'Praxis Süd-West' }));
        await saving;
        expect(targets().entities.t1.name).toBe('Praxis Süd');
        expect(targets().drafts.t1.name).toBe('Praxis Süd-West');

        // a new key: only the key is new
        post.mockReturnValueOnce(answer({ ...NORTH, name: 'Praxis Süd', secret: 'key-4' }));
        await store.dispatch(renewTargetSecret({ id: 't1' }));
        expect(targets().entities.t1.secret).toBe('key-4');
        expect(targets().drafts.t1.name).toBe('Praxis Süd-West');
    });

    it('keepsWhatIsTypedWhileANewTargetIsBeingAdded', async () => {
        store.dispatch(targetAddStarted());
        store.dispatch(targetDraftChanged({ key: NEW_TARGET, field: 'name', value: 'Labor' }));
        post.mockReturnValueOnce(answer({ ...NORTH, id: 't2', name: 'Labor' }));
        const adding = store.dispatch(addTarget());
        store.dispatch(targetDraftChanged({ key: NEW_TARGET, field: 'name', value: 'Labor Mitte' }));
        await adding;
        expect(targets().drafts[NEW_TARGET]).toBeUndefined();
        expect(targets().entities.t2.name).toBe('Labor');
        expect(targets().drafts.t2.name).toBe('Labor Mitte');
    });

    it('saysWhyATargetWasRefused', async () => {
        put.mockReturnValueOnce(Promise.reject(new Error('refused')));
        await store.dispatch(applyTarget({ id: 't1' }));
        expect(targets()).toMatchObject({ busy: null, error: { fallbackKey: 'forms.targets.invalid' } });
    });
});
