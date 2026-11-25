import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { addTarget, applyTarget, openTargets, removeTarget, renewTargetSecret, tryTarget } from '../control/DeliveryRequests.js';
import { targetDraft } from './Delivery.js';

/** The other targets of a form by id, in the order the server sends them. */
const targetsAdapter = createEntityAdapter();

/** The key of the draft of a target being added. */
export const NEW_TARGET = 'new';

/**
 * More targets of the form being edited: the targets, a draft per target (and NEW_TARGET while one is added), busy: the
 * key of the target a request is for, message { key, values }, error: errorInfo. Saved on their own, apart from the form.
 */
const initialState = targetsAdapter.getInitialState({ formId: null, loading: true, drafts: {}, busy: null, message: null, error: null });

/** A request for a target started: the last message and error go. */
const started = (state, { meta }) => {
    Object.assign(state, { busy: meta.arg?.id ?? NEW_TARGET, message: null, error: null });
};

const failed = (state, { payload }) => {
    Object.assign(state, { busy: null, error: payload });
};

/** A target saved anew: it and its draft, and what to say. */
const savedAnew = (key, state, saved) => {
    targetsAdapter.setOne(state, saved);
    state.drafts[saved.id] = targetDraft(saved);
    Object.assign(state, { busy: null, message: { key, values: { name: saved.name } } });
};

const formTargetsSlice = createSlice({
    name: 'formTargets',
    initialState,
    reducers: {
        /** A field of a target's draft typed or chosen: key of the target, field, value. */
        targetDraftChanged: (state, { payload: { key, field, value } }) => {
            state.drafts[key][field] = value;
        },
        targetAddStarted: (state) => {
            state.drafts[NEW_TARGET] = targetDraft(null);
        },
        targetAddCancelled: (state) => {
            delete state.drafts[NEW_TARGET];
        },
        targetSecretCopied: (state) => {
            state.message = { key: 'forms.delivery.copied', values: {} };
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openTargets.pending, (state, { meta }) => ({ ...initialState, formId: meta.arg }))
            .addCase(openTargets.fulfilled, (state, { payload: targets }) => {
                targetsAdapter.setAll(state, targets);
                Object.assign(state, { loading: false, drafts: Object.fromEntries(targets.map(target => [target.id, targetDraft(target)])) });
            })
            .addCase(openTargets.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            .addCase(applyTarget.pending, started)
            .addCase(applyTarget.fulfilled, (state, { payload }) => savedAnew('forms.targets.saved', state, payload))
            .addCase(applyTarget.rejected, failed)
            .addCase(addTarget.pending, started)
            .addCase(addTarget.fulfilled, (state, { payload }) => {
                delete state.drafts[NEW_TARGET];
                savedAnew('forms.targets.created', state, payload);
            })
            .addCase(addTarget.rejected, failed)
            .addCase(removeTarget.pending, started)
            .addCase(removeTarget.fulfilled, (state, { meta }) => {
                targetsAdapter.removeOne(state, meta.arg.id);
                delete state.drafts[meta.arg.id];
                Object.assign(state, { busy: null, message: { key: 'forms.targets.deleted', values: { name: meta.arg.name } } });
            })
            .addCase(removeTarget.rejected, failed)
            .addCase(tryTarget.pending, started)
            .addCase(tryTarget.fulfilled, (state, { payload: result }) => {
                Object.assign(state, { busy: null, message: { key: 'forms.delivery.tested', values: { status: result.status } } });
            })
            .addCase(tryTarget.rejected, failed)
            .addCase(renewTargetSecret.pending, started)
            .addCase(renewTargetSecret.fulfilled, (state, { payload }) => savedAnew('forms.delivery.renewed', state, payload))
            .addCase(renewTargetSecret.rejected, failed);
    },
});

/** The targets as a list (the store keeps them by id). */
export const { selectAll: selectTargets } = targetsAdapter.getSelectors();

export const { targetDraftChanged, targetAddStarted, targetAddCancelled, targetSecretCopied } = formTargetsSlice.actions;
export default formTargetsSlice.reducer;
