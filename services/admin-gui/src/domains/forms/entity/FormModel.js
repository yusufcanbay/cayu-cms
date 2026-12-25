import { CONDITION, FIELD_TYPE } from '../../../shared/contracts.js';

/*
 * Form definition as the builder edits it — pure functions, no DOM: steps, fields, conditions.
 * {steps: [{id, title: {view: text}, fields: [{id, type, label, required, …, condition}]}], consentPageId, …}
 */

/** In the order the builder offers them (services/contracts/forms.json). */
export const FIELD_TYPES = Object.values(FIELD_TYPE);
/** Fields with an answer (a note only shows text). */
export const hasAnswer = (field) => field.type !== FIELD_TYPE.NOTE;
/** The consent to the privacy policy: always required, at most one per form, its id is always this one (the server checks it). */
export const CONSENT_ID = 'consent';
export const isConsent = (field) => field.type === FIELD_TYPE.CONSENT;
/** Whether the form asks for the consent — without it the website sends the answers anyway, so publishing warns. */
export const hasConsent = (definition) => allFields(normalize(definition)).some(isConsent);
/** The kinds of the palette's fields — the consent has a group of its own (it is there or not, at most once). */
export const PALETTE_TYPES = FIELD_TYPES.filter(type => type !== FIELD_TYPE.CONSENT);
/** The step the consent stands in, or null. */
export const consentStep = (definition) => definition.steps.find(step => step.fields.some(isConsent)) ?? null;
/** The kinds a field can be changed into: the consent stays what it is, no other field becomes it (its id is fixed). */
export const changeableTypes = (field) => (isConsent(field) ? [FIELD_TYPE.CONSENT] : FIELD_TYPES.filter(type => type !== FIELD_TYPE.CONSENT));
/** The kinds of field the browser can fill in from what it knows (name, mail …). */
export const AUTOFILL_TYPES = [FIELD_TYPE.TEXT, FIELD_TYPE.EMAIL, FIELD_TYPE.PHONE, FIELD_TYPE.DATE];
export const CONDITION_TYPES = Object.values(CONDITION);

/** The older shape {fields: [...]} as one step, so the builder always works with steps. */
export function normalize(definition) {
    const result = { ...definition };
    if (!result.steps) {
        result.steps = [{ id: 's1', title: {}, fields: result.fields ?? [] }];
    }
    delete result.fields;
    result.steps = result.steps.map(step => ({ ...step, title: step.title ?? {}, fields: step.fields ?? [] }));
    return result;
}

export function allFields(definition) {
    return definition.steps.flatMap(step => step.fields);
}

export function findField(definition, id) {
    return allFields(definition).find(field => field.id === id) ?? null;
}

/** Next free id "feld-1", "schritt-2" … (field ids are input names on the website, people never see them). */
export function nextId(used, prefix) {
    const ids = new Set(used);
    let next = ids.size + 1;
    while (ids.has(`${prefix}-${next}`)) {
        next++;
    }
    return `${prefix}-${next}`;
}

/** A new field of a type, its label in the language being edited. */
export function newField(definition, type, view, label) {
    if (type === FIELD_TYPE.CONSENT) {
        // no label of its own: the website says the usual sentence with the link to the privacy page
        return { id: CONSENT_ID, type, label: {}, required: true };
    }
    const field = { id: nextId(allFields(definition).map(existing => existing.id), 'feld'), type, label: { [view]: label } };
    if (hasAnswer(field)) {
        field.required = false;
    }
    if (type === FIELD_TYPE.SELECT) {
        field.options = [{ value: 'option-1', label: {} }, { value: 'option-2', label: {} }];
    }
    if (type === FIELD_TYPE.TEXT) {
        field.maxLength = 200;
    }
    if (type === FIELD_TYPE.TEXTAREA) {
        field.maxLength = 5000;
    }
    return field;
}

/** Changes the type and drops what the new one does not have. */
export function changeType(field, type) {
    if (!changeableTypes(field).includes(type)) {
        return;
    }
    field.type = type;
    if (type === FIELD_TYPE.SELECT && !field.options?.length) {
        field.options = [{ value: 'option-1', label: {} }];
    }
    if (type !== FIELD_TYPE.SELECT) {
        delete field.options;
    }
    if (type === FIELD_TYPE.TEXT || type === FIELD_TYPE.TEXTAREA) {
        field.maxLength = field.maxLength ?? (type === FIELD_TYPE.TEXT ? 200 : 5000);
    } else {
        delete field.maxLength;
    }
    if (type !== FIELD_TYPE.CHECKBOX) {
        delete field.linkPageId;
        delete field.linkLabel;
    }
    if (!AUTOFILL_TYPES.includes(type)) {
        delete field.autocomplete;
    }
    if (!hasAnswer(field)) {
        delete field.required;
    } else if (field.required === undefined) {
        field.required = false;
    }
}

/** Moves an item within an array (drag and drop, or the move buttons). */
export function move(items, from, to) {
    if (from === to || from < 0 || to < 0 || from >= items.length || to >= items.length) {
        return false;
    }
    const [item] = items.splice(from, 1);
    items.splice(to, 0, item);
    return true;
}

/** Removes a field; conditions that looked at it go with dropBrokenConditions. */
export function removeField(definition, id) {
    for (const step of definition.steps) {
        step.fields = step.fields.filter(field => field.id !== id);
    }
}

/**
 * Fields a condition of this field may look at: with an answer, above it in its step or in an earlier step (they are
 * answered first) — by step, for the choice list.
 */
export function conditionTargets(definition, fieldId) {
    const groups = [];
    for (const step of definition.steps) {
        const index = step.fields.findIndex(field => field.id === fieldId);
        // the consent always has the same answer: nothing to decide on
        const fields = (index >= 0 ? step.fields.slice(0, index) : step.fields).filter(field => hasAnswer(field) && !isConsent(field));
        if (fields.length) {
            groups.push({ step, fields });
        }
        if (index >= 0) {
            break;
        }
    }
    return groups;
}

/** Whether a condition still fits the field it looks at (trigger: null when that is gone or no longer stands before). */
function fits(condition, trigger) {
    if (!trigger || !conditionTypesFor(trigger).includes(condition.type)) {
        return false;
    }
    if (condition.type === CONDITION.EQUALS) {
        return trigger.options.some(option => option.value === condition.value);
    }
    return true;
}

/** Takes answers that are gone out of "is one of"; false when none is left (none ticked yet is fine: still being chosen). */
function keepsAnswers(condition, trigger) {
    if (condition.type !== CONDITION.IN || !condition.values?.length) {
        return true;
    }
    condition.values = condition.values.filter(value => trigger.options.some(option => option.value === value));
    return condition.values.length > 0;
}

/**
 * Removes the conditions that no longer fit after a change — their field deleted, moved behind or of another type, their
 * answer deleted; the server would refuse the form. Returns the ids of the fields that are now always shown.
 */
export function dropBrokenConditions(definition) {
    const broken = allFields(definition).filter(field => field.condition).filter(({ id, condition }) => {
        const targets = conditionTargets(definition, id).flatMap(group => group.fields);
        const trigger = targets.find(target => target.id === condition.field) ?? null;
        return !fits(condition, trigger) || !keepsAnswers(condition, trigger);
    });
    broken.forEach(field => {
        delete field.condition;
    });
    return broken.map(field => field.id);
}

/** Conditions that make sense for the answer of a field: choices compare values, everything else filled/empty. */
export function conditionTypesFor(trigger) {
    return trigger?.type === FIELD_TYPE.SELECT ? CONDITION_TYPES : [CONDITION.FILLED, CONDITION.EMPTY];
}

/** Condition on a trigger with a sensible start value. */
export function newCondition(trigger, type = conditionTypesFor(trigger)[0]) {
    if (type === CONDITION.EQUALS) {
        return { field: trigger.id, type, value: trigger.options?.[0]?.value ?? '' };
    }
    if (type === CONDITION.IN) {
        return { field: trigger.id, type, values: [] };
    }
    return { field: trigger.id, type };
}

/** Count of fields with an answer, for the form list (the consent is no question). */
export function answerCount(definition) {
    return allFields(normalize(definition)).filter(field => hasAnswer(field) && !isConsent(field)).length;
}
