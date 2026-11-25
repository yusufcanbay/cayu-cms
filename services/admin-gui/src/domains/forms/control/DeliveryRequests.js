import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { deliveryBody, targetBody } from '../entity/Delivery.js';
import { createTarget, deleteTarget, loadDelivery, loadTargets, newDeliverySecret, newTargetSecret, saveDelivery, saveTarget, testDelivery,
    testTarget } from './FormControl.js';

// own file next to FormControl: the slices need these for their extraReducers (one file would be a cycle, like audit)

/** The fallback when the server refuses a target: name, mail or endpoint. */
const TARGET_INVALID = 'forms.targets.invalid';

/** A request about the form's delivery: its answer, or why it failed. */
const delivery = (type, request) => createAsyncThunk(type, async (arg, { getState, rejectWithValue }) => {
    try {
        return await request(getState().formDelivery, arg);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** Where the answers of the form go, as saved. */
export const openDelivery = createAsyncThunk('formDelivery/open', async (formId, { rejectWithValue }) => {
    try {
        return await loadDelivery(formId);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const applyDelivery = delivery('formDelivery/save', (state) => saveDelivery(state.formId, deliveryBody(state.draft)));
/** A test message to the endpoint: its answer status. */
export const tryDelivery = delivery('formDelivery/test', (state) => testDelivery(state.formId));
export const renewDeliverySecret = delivery('formDelivery/renew', (state) => newDeliverySecret(state.formId));

/** A request about a target (id; 'new' for one being added): its answer, or why it failed. */
const target = (type, request) => createAsyncThunk(type, async (arg, { getState, rejectWithValue }) => {
    try {
        return await request(getState().formTargets, arg);
    } catch (err) {
        return rejectWithValue(errorInfo(err, TARGET_INVALID));
    }
});

/** The other targets of the form. */
export const openTargets = createAsyncThunk('formTargets/open', async (formId, { rejectWithValue }) => {
    try {
        return await loadTargets(formId);
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const applyTarget = target('formTargets/save', (state, { id }) => saveTarget(state.formId, id, targetBody(state.drafts[id])));
export const addTarget = target('formTargets/create', (state) => createTarget(state.formId, targetBody(state.drafts.new)));
export const removeTarget = target('formTargets/remove', (state, { id }) => deleteTarget(state.formId, id));
export const tryTarget = target('formTargets/test', (state, { id }) => testTarget(state.formId, id));
export const renewTargetSecret = target('formTargets/renew', (state, { id }) => newTargetSecret(state.formId, id));
