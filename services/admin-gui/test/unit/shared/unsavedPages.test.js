// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, put, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { cssTyped } from '../../../src/domains/design/entity/CustomCssSlice.js';
import { labelTyped } from '../../../src/domains/menu/entity/MenuSlice.js';
import { saveMenuOf } from '../../../src/domains/menu/control/MenuRequests.js';
import { fieldAdded, formChanged, partChosen } from '../../../src/domains/forms/entity/FormBuilderSlice.js';
import { FORM } from '../../../src/domains/forms/entity/FormBuilder.js';
import { deliveryDraftChanged, deliveryKindChosen } from '../../../src/domains/forms/entity/FormDeliverySlice.js';
import { NEW_TARGET, targetAddStarted, targetDraftChanged } from '../../../src/domains/forms/entity/FormTargetsSlice.js';
import { removeForm } from '../../../src/domains/forms/control/FormBuilderRequests.js';
import '../../../src/domains/design/boundary/CustomCssPage.js';
import '../../../src/domains/menu/boundary/MenuPage.js';
import '../../../src/domains/forms/boundary/FormBuilderPage.js';

const SITE = { defaultLanguage: 'de', languages: ['de'] };
const FORM_SAVED = { id: 'f1', name: 'Termin', recipientEmail: 'praxis@example.org',
    definition: { steps: [{ id: 's1', title: {}, fields: [{ id: 'feld-1', type: 'text', label: { de: 'Name' }, required: false, maxLength: 200 }] }] } };
const NORTH = { id: 't1', name: 'Praxis Nord', recipientEmail: 'nord@example.org', webhookUrl: null, auth: { kind: 'none' } };

/** What the server answers, by address; the list of all others is empty. */
const ANSWERS = {
    '/api/admin/settings/site': SITE,
    '/api/admin/menus/MAIN': [{ labels: { de: 'Start' }, pageId: null, url: '/', level: 0 }],
    '/api/admin/forms/f1': FORM_SAVED,
    '/api/admin/forms/f1/delivery': { webhookUrl: null, auth: { kind: 'none' }, secret: null, allowsPrivate: false },
    '/api/admin/forms/f1/targets': [NORTH],
    '/api/admin/settings/custom-css': { css: '', active: true },
};

/** What the router gets back when the page may not be left yet. */
const PREVENTED = 'prevented';
const commands = { prevent: () => PREVENTED };

/** The page as the router puts it into the admin, once it is loaded. */
async function mount(tag, loaded) {
    const page = document.createElement(tag);
    page.onBeforeEnter?.({ params: { id: 'f1' }, search: '' });
    document.body.appendChild(page);
    await waitFor(() => expect(loaded(store.getState())).toBe(true));
    return page;
}

/** Whether closing the tab asks first. */
function closingAsks() {
    const event = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(event);
    return event.defaultPrevented;
}

/** Leaves for another page of the admin and answers the question: what the router gets back. */
async function leaveAndAnswer(page, button) {
    const left = page.onBeforeLeave({}, commands);
    await userEvent.click(await screen.findByRole('button', { name: button }));
    return left;
}

beforeEach(() => {
    vi.clearAllMocks();
    apiGet.mockImplementation(async (url) => ({ data: structuredClone(ANSWERS[url] ?? []) }));
});

afterEach(() => {
    document.body.replaceChildren();
});

const menuLoaded = (state) => !state.menu.loading;
const formLoaded = (state) => !state.formBuilder.loading && !state.formDelivery.loading && !state.formTargets.loading;
const renamed = (name) => labelTyped({ menu: 'MAIN', index: 0, view: 'de', label: name });

describe('a page with changes not saved', () => {
    it.each([
        ['cayu-custom-css-page', (state) => Boolean(state.customCss.saved), () => cssTyped('a { color: red }')],
        ['cayu-menu-page', menuLoaded, () => renamed('Neu')],
        ['cayu-form-builder-page', formLoaded, () => formChanged({ key: 'name', value: 'Neu' })],
    ])('%s asks before it is left', async (tag, loaded, change) => {
        const page = await mount(tag, loaded);
        expect(await page.onBeforeLeave({}, commands)).toBeUndefined();
        expect(closingAsks()).toBe(false);

        store.dispatch(change());
        expect(closingAsks()).toBe(true);
        expect(await leaveAndAnswer(page, 'common.cancel')).toBe(PREVENTED);
        expect(await leaveAndAnswer(page, 'common.leave')).toBeUndefined();

        page.remove();
        expect(closingAsks()).toBe(false);
    });

    it('asksWhileTheMenuIsStillBeingSaved', async () => {
        await mount('cayu-menu-page', menuLoaded);
        store.dispatch(renamed('Neu'));
        let answered;
        put.mockReturnValueOnce(new Promise(resolve => { answered = resolve; }));
        const saving = store.dispatch(saveMenuOf('MAIN'));
        expect(closingAsks()).toBe(true);
        answered({ data: [] });
        await saving;
        expect(closingAsks()).toBe(false);
    });
});

describe('the form builder', () => {
    it('asksForAnEndpointOrTargetTypedButNotAppliedToo', async () => {
        await mount('cayu-form-builder-page', formLoaded);
        store.dispatch(deliveryKindChosen('webhook'));
        expect(closingAsks()).toBe(false);
        store.dispatch(deliveryDraftChanged({ key: 'url', value: 'https://example.org/hook' }));
        expect(closingAsks()).toBe(true);
        store.dispatch(deliveryKindChosen('mail'));
        expect(closingAsks()).toBe(false);

        store.dispatch(targetAddStarted());
        expect(closingAsks()).toBe(false);
        store.dispatch(targetDraftChanged({ key: NEW_TARGET, field: 'name', value: 'Praxis Süd' }));
        expect(closingAsks()).toBe(true);

        // the form deleted: nothing left to keep
        remove.mockResolvedValueOnce({ data: null });
        await store.dispatch(removeForm());
        expect(closingAsks()).toBe(false);
    });

    it('keepsWhatIsTypedForATargetWhileAFieldIsLookedAt', async () => {
        const page = await mount('cayu-form-builder-page', formLoaded);
        store.dispatch(targetDraftChanged({ key: 't1', field: 'name', value: 'Praxis Süd' }));
        store.dispatch(deliveryKindChosen('webhook'));
        store.dispatch(partChosen('feld-1'));
        await waitFor(() => expect(page.querySelector('cayu-form-targets')).toBeNull());
        store.dispatch(partChosen(FORM));
        await waitFor(() => expect(page.querySelector('cayu-form-targets')).not.toBeNull());
        await waitFor(() => expect(formLoaded(store.getState())).toBe(true));
        expect(store.getState().formTargets.drafts.t1.name).toBe('Praxis Süd');
        expect(store.getState().formDelivery.draft.kind).toBe('webhook');
    });

    it('showsTheFormAsSavedWhenOpenedAgain', async () => {
        const page = await mount('cayu-form-builder-page', formLoaded);
        store.dispatch(fieldAdded({ type: 'text', label: 'Neu' }));
        store.dispatch(targetDraftChanged({ key: 't1', field: 'name', value: 'Praxis Süd' }));
        page.remove();
        await mount('cayu-form-builder-page', formLoaded);
        expect(store.getState().formTargets.drafts.t1.name).toBe(NORTH.name);
        expect(closingAsks()).toBe(false);
    });
});
