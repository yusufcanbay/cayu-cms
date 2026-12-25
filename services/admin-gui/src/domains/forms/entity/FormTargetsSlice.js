import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { addTarget, applyTarget, openTargets, removeTarget, renewTargetSecret, tryTarget } from '../control/DeliveryRequests.js';
import { removeForm } from '../control/FormBuilderRequests.js';
import { targetDraft } from './Delivery.js';

/** The other targets of a form by id, in the order the server sends them. */
const targetsAdapter = createEntityAdapter();

/** The key of the draft of a target being added. */
export const NEW_TARGET = 'new';

/**
 * More targets of the form being edited: the targets, a draft per target (and NEW_TARGET while one is added), typed: the
 * keys whose draft was changed since it was last sent, busy: the key of the target a request is for, message
 * { key, values }, error: errorInfo. Saved on their own, apart from the form.
 */
const initialState = targetsAdapter.getInitialState({ formId: null, loading: true, drafts: {}, typed: {}, busy: null, message: null, error: null });

/** A request for a target started: the last message and error go. */
const started = (state, { meta }) => {
    Object.assign(state, { busy: meta.arg?.id ?? NEW_TARGET, message: null, error: null });
};

const failed = (state, { payload }) => {
    Object.assign(state, { busy: null, error: payload });
};

/** The draft as it is now goes to the server: what is typed meanwhile counts as changed again. */
const sent = (state, action) => {
    started(state, action);
    state.typed[state.busy] = false;
};

/** A target as saved now, and what to say; its draft is not touched. */
const savedAnew = (key, state, saved) => {
    targetsAdapter.setOne(state, saved);
    Object.assign(state, { busy: null, message: { key, values: { name: saved.name } } });
};

const formTargetsSlice = createSlice({
    name: 'formTargets',
    initialState,
    reducers: {
        /** A field of a target's draft typed or chosen: key of the target, field, value. */
        targetDraftChanged: (state, { payload: { key, field, value } }) => {
            state.drafts[key][field] = value;
            state.typed[key] = true;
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
            .addCase(applyTarget.pending, sent)
            .addCase(applyTarget.fulfilled, (state, { payload: saved }) => {
                savedAnew('forms.targets.saved', state, saved);
                if (!state.typed[saved.id]) {
                    state.drafts[saved.id] = targetDraft(saved);
                }
            })
            .addCase(applyTarget.rejected, failed)
            .addCase(addTarget.pending, sent)
            .addCase(addTarget.fulfilled, (state, { payload: saved }) => {
                savedAnew('forms.targets.created', state, saved);
                // typed while it was added: goes on in the target now there
                state.drafts[saved.id] = state.typed[NEW_TARGET] ? state.drafts[NEW_TARGET] : targetDraft(saved);
                delete state.drafts[NEW_TARGET];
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
            // only the key is new: what is being typed stays
            .addCase(renewTargetSecret.fulfilled, (state, { payload }) => savedAnew('forms.delivery.renewed', state, payload))
            .addCase(renewTargetSecret.rejected, failed)
            // nothing left to keep: the page leaves without asking
            .addCase(removeForm.fulfilled, () => initialState);
    },
});

/** The targets as a list (the store keeps them by id). */
export const { selectAll: selectTargets } = targetsAdapter.getSelectors();

export const { targetDraftChanged, targetAddStarted, targetAddCancelled, targetSecretCopied } = formTargetsSlice.actions;
export default formTargetsSlice.reducer;
