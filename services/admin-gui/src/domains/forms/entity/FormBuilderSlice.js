import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { siteViews, isEasy } from '../../../shared/utils/views.js';
import { FIELD_TYPE } from '../../../shared/contracts.js';
import { openFormBuilder, removeForm, saveFormDraft } from '../control/FormBuilderRequests.js';
import { CONSENT_ID, changeType, consentStep, dropBrokenConditions, findField, move, newField, nextId, removeField } from './FormModel.js';
import { FORM, STEP, activeStep, clampMaxLength, putText, selectionInStep, textHolder } from './FormBuilder.js';

/**
 * The form builder: the form as edited (draft, saved as a whole), the language whose texts are edited (view), the step
 * shown, what is chosen (a field id, FORM or STEP), dirty: changed since it was last sent to the server, alwaysShown: ids of the
 * fields that lost their condition with the last change (it no longer fitted), message: key, error: errorInfo.
 */
const initialState = { loading: true, form: null, view: null, activeStepId: null, selected: FORM, dirty: false, saving: false, alwaysShown: [],
    message: null, error: null };

/** Every change of the form goes through here: marks it as changed and drops conditions that no longer fit. */
const edit = (change) => (state, action) => {
    change(state.form.definition, action.payload, state);
    state.alwaysShown = dropBrokenConditions(state.form.definition);
    state.dirty = true;
    state.message = null;
};

/** The field an action is about (payload.id). */
const fieldOf = (definition, payload) => findField(definition, payload.id);

const formBuilderSlice = createSlice({
    name: 'formBuilder',
    initialState,
    reducers: {
        /** Name or recipient of the form. */
        formChanged: edit((definition, { key, value }, state) => {
            state.form[key] = value;
        }),
        /** A text in the language being edited: target says whose (see FormBuilder.textHolder). */
        textChanged: edit((definition, { target, key, value }, state) => {
            putText(textHolder(definition, target), key, state.view, value);
        }),
        privacyPageChosen: edit((definition, pageId) => {
            if (pageId) {
                definition.consentPageId = pageId;
            } else {
                delete definition.consentPageId;
            }
        }),
        stepAdded: edit((definition, { title }, state) => {
            const id = nextId(definition.steps.map(step => step.id), 'schritt');
            definition.steps.push({ id, title: { [state.view]: title }, fields: [] });
            Object.assign(state, { activeStepId: id, selected: STEP });
        }),
        /** The step shown deleted, with its fields. */
        stepRemoved: edit((definition, _, state) => {
            const step = activeStep(definition, state.activeStepId);
            step.fields.map(field => field.id).forEach(id => removeField(definition, id));
            definition.steps = definition.steps.filter(other => other.id !== step.id);
            Object.assign(state, { activeStepId: definition.steps[0].id, selected: FORM });
        }),
        stepMoved: edit((definition, { from, to }) => {
            move(definition.steps, from, to);
        }),
        fieldAdded: edit((definition, { type, label }, state) => {
            const field = newField(definition, type, state.view, label);
            activeStep(definition, state.activeStepId).fields.push(field);
            state.selected = field.id;
        }),
        /** The consent from its own group: shown and chosen if the form has it, else added at the end of the last step (after all questions). */
        consentChosen(state) {
            const definition = state.form.definition;
            let step = consentStep(definition);
            if (!step) {
                step = definition.steps.at(-1);
                step.fields.push(newField(definition, FIELD_TYPE.CONSENT, state.view));
                state.dirty = true;
                state.message = null;
            }
            state.activeStepId = step.id;
            state.selected = CONSENT_ID;
        },
        fieldRemoved: edit((definition, { id }, state) => {
            removeField(definition, id);
            state.selected = FORM;
        }),
        /** A field moved within its step. */
        fieldMoved: edit((definition, { stepId, from, to }) => {
            move(definition.steps.find(step => step.id === stepId).fields, from, to);
        }),
        fieldMovedToStep: edit((definition, { id, stepId }, state) => {
            const field = fieldOf(definition, { id });
            const from = definition.steps.find(step => step.fields.some(other => other.id === id));
            from.fields = from.fields.filter(other => other.id !== id);
            definition.steps.find(step => step.id === stepId).fields.push(field);
            state.activeStepId = stepId;
        }),
        fieldTypeChanged: edit((definition, payload) => {
            changeType(fieldOf(definition, payload), payload.type);
        }),
        requiredChanged: edit((definition, payload) => {
            fieldOf(definition, payload).required = payload.required;
        }),
        autofillChosen: edit((definition, payload) => {
            const field = fieldOf(definition, payload);
            if (payload.autocomplete) {
                field.autocomplete = payload.autocomplete;
            } else {
                delete field.autocomplete;
            }
        }),
        maxLengthChanged: edit((definition, payload) => {
            fieldOf(definition, payload).maxLength = clampMaxLength(payload.maxLength);
        }),
        optionAdded: edit((definition, payload) => {
            const field = fieldOf(definition, payload);
            field.options.push({ value: nextId(field.options.map(option => option.value), 'option'), label: {} });
        }),
        optionRemoved: edit((definition, payload) => {
            fieldOf(definition, payload).options.splice(payload.index, 1);
        }),
        /** The page a checkbox links; without one, its link text goes too. */
        linkPageChosen: edit((definition, payload) => {
            const field = fieldOf(definition, payload);
            if (payload.pageId) {
                field.linkPageId = payload.pageId;
            } else {
                delete field.linkPageId;
                delete field.linkLabel;
            }
        }),
        /** "Immer sichtbar" (condition null) or "Nur wenn …". */
        conditionChanged: edit((definition, payload) => {
            const field = fieldOf(definition, payload);
            if (payload.condition) {
                field.condition = payload.condition;
            } else {
                delete field.condition;
            }
        }),
        conditionValueChosen: edit((definition, payload) => {
            fieldOf(definition, payload).condition.value = payload.value;
        }),
        /** One answer of a choice ticked or unticked for "is one of". */
        conditionValueTicked: edit((definition, { id, value, ticked }) => {
            const condition = findField(definition, id).condition;
            condition.values = (condition.values ?? []).filter(other => other !== value);
            if (ticked) {
                condition.values.push(value);
            }
        }),
        /** A field, the step (STEP) or the form (FORM) chosen for the settings. */
        partChosen: (state, { payload: selected }) => {
            state.selected = selected;
        },
        stepChosen: (state, { payload: stepId }) => {
            const step = activeStep(state.form.definition, stepId);
            Object.assign(state, { activeStepId: step.id, selected: selectionInStep(state.form.definition, state.selected, step) });
        },
        viewChosen: (state, { payload: view }) => {
            state.view = view;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openFormBuilder.pending, () => initialState)
            .addCase(openFormBuilder.fulfilled, (state, { payload: { form, site } }) => {
                // easy-language texts fall back to their language — only real languages are edited
                const view = siteViews(site).filter(candidate => !isEasy(candidate))[0];
                Object.assign(state, { loading: false, form, view, activeStepId: form.definition.steps[0].id });
            })
            .addCase(openFormBuilder.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            // the form as it is now goes to the server: changes meanwhile make it unsaved again and stay
            .addCase(saveFormDraft.pending, (state) => {
                Object.assign(state, { saving: true, dirty: false, message: null, error: null });
            })
            .addCase(saveFormDraft.fulfilled, (state, { payload: form }) => {
                state.saving = false;
                if (state.dirty) {
                    // what was typed meanwhile stays, on top of what was just saved
                    state.form.version = form.version;
                } else {
                    Object.assign(state, { form, message: 'forms.saved' });
                }
            })
            .addCase(saveFormDraft.rejected, (state, { payload }) => {
                Object.assign(state, { saving: false, dirty: true, error: payload });
            })
            // nothing left to keep: the page leaves without asking
            .addCase(removeForm.fulfilled, (state) => {
                state.dirty = false;
            })
            .addCase(removeForm.rejected, (state, { payload }) => {
                state.error = payload;
            });
    },
});

/** The kinds of field with a maximum length. */
export const WITH_MAX_LENGTH = [FIELD_TYPE.TEXT, FIELD_TYPE.TEXTAREA];

export const { formChanged, textChanged, privacyPageChosen, stepAdded, stepRemoved, stepMoved, fieldAdded, consentChosen, fieldRemoved, fieldMoved,
    fieldMovedToStep, fieldTypeChanged, requiredChanged, autofillChosen, maxLengthChanged, optionAdded, optionRemoved, linkPageChosen,
    conditionChanged, conditionValueChosen, conditionValueTicked, partChosen, stepChosen, viewChosen } = formBuilderSlice.actions;
export default formBuilderSlice.reducer;
