import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { applyDelivery, openDelivery, renewDeliverySecret, tryDelivery } from '../control/DeliveryRequests.js';
import { deliveryDraft } from './Delivery.js';

/**
 * Where the answers of the form being edited go: what is saved (with the key to check the signature), the draft
 * (kind, endpoint, sign-in), busy, message { key, values }, error: errorInfo. Saved on its own, apart from the form.
 */
const initialState = { formId: null, loading: true, saved: null, draft: null, busy: false, message: null, error: null };

/** A request started: the last message and error go. */
const started = (state) => {
    Object.assign(state, { busy: true, message: null, error: null });
};

const failed = (state, { payload }) => {
    Object.assign(state, { busy: false, error: payload });
};

/** Saved anew (applied, or a new key): what is saved and the draft from it. */
const savedAnew = (key) => (state, { payload: saved }) => {
    Object.assign(state, { busy: false, saved, draft: deliveryDraft(saved), message: { key: key(saved), values: {} } });
};

const formDeliverySlice = createSlice({
    name: 'formDelivery',
    initialState,
    reducers: {
        deliveryKindChosen: (state, { payload: kind }) => {
            Object.assign(state, { message: null, error: null });
            state.draft.kind = kind;
        },
        /** The endpoint or its sign-in typed. */
        deliveryDraftChanged: (state, { payload: { key, value } }) => {
            state.draft[key] = value;
        },
        deliverySecretCopied: (state) => {
            state.message = { key: 'forms.delivery.copied', values: {} };
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openDelivery.pending, (state, { meta }) => ({ ...initialState, formId: meta.arg }))
            .addCase(openDelivery.fulfilled, (state, { payload: saved }) => {
                Object.assign(state, { loading: false, saved, draft: deliveryDraft(saved) });
            })
            .addCase(openDelivery.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            .addCase(applyDelivery.pending, started)
            .addCase(applyDelivery.fulfilled, savedAnew(saved => (saved.webhookUrl ? 'forms.delivery.savedWebhook' : 'forms.delivery.savedMail')))
            .addCase(applyDelivery.rejected, failed)
            .addCase(tryDelivery.pending, started)
            .addCase(tryDelivery.fulfilled, (state, { payload: result }) => {
                Object.assign(state, { busy: false, message: { key: 'forms.delivery.tested', values: { status: result.status } } });
            })
            .addCase(tryDelivery.rejected, failed)
            .addCase(renewDeliverySecret.pending, started)
            // only the key is new: the endpoint being typed stays
            .addCase(renewDeliverySecret.fulfilled, (state, { payload: saved }) => {
                Object.assign(state, { busy: false, saved, message: { key: 'forms.delivery.renewed', values: {} } });
            })
            .addCase(renewDeliverySecret.rejected, failed);
    },
});

export const { deliveryKindChosen, deliveryDraftChanged, deliverySecretCopied } = formDeliverySlice.actions;
export default formDeliverySlice.reducer;
