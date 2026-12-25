import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { applyDelivery, openDelivery, renewDeliverySecret, tryDelivery } from '../control/DeliveryRequests.js';
import { removeForm } from '../control/FormBuilderRequests.js';
import { deliveryDraft } from './Delivery.js';

/**
 * Where the answers of the form being edited go: what is saved (with the key to check the signature), the draft
 * (kind, endpoint, sign-in), typed: whether the draft was changed since it was last sent, busy, message { key, values }, error: errorInfo. Saved on its own, apart from the form.
 */
const initialState = { formId: null, loading: true, saved: null, draft: null, typed: false, busy: false, message: null, error: null };

/** A request started: the last message and error go. */
const started = (state) => {
    Object.assign(state, { busy: true, message: null, error: null });
};

const failed = (state, { payload }) => {
    Object.assign(state, { busy: false, error: payload });
};

const formDeliverySlice = createSlice({
    name: 'formDelivery',
    initialState,
    reducers: {
        deliveryKindChosen: (state, { payload: kind }) => {
            Object.assign(state, { typed: true, message: null, error: null });
            state.draft.kind = kind;
        },
        /** The endpoint or its sign-in typed. */
        deliveryDraftChanged: (state, { payload: { key, value } }) => {
            state.draft[key] = value;
            state.typed = true;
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
            .addCase(applyDelivery.pending, (state) => {
                started(state);
                state.typed = false;
            })
            .addCase(applyDelivery.fulfilled, (state, { payload: saved }) => {
                const key = saved.webhookUrl ? 'forms.delivery.savedWebhook' : 'forms.delivery.savedMail';
                Object.assign(state, { busy: false, saved, message: { key, values: {} } });
                // typed while it was applied: stays, to be applied next
                if (!state.typed) {
                    state.draft = deliveryDraft(saved);
                }
            })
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
            .addCase(renewDeliverySecret.rejected, failed)
            // nothing left to keep: the page leaves without asking
            .addCase(removeForm.fulfilled, () => initialState);
    },
});

export const { deliveryKindChosen, deliveryDraftChanged, deliverySecretCopied } = formDeliverySlice.actions;
export default formDeliverySlice.reducer;
