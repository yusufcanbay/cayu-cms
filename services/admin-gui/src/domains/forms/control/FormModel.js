import { CONDITION, FIELD_TYPE } from '../../../shared/contracts.js';

/*
 * Form definition as the builder edits it — pure functions, no DOM: steps, fields, conditions.
 * {steps: [{id, title: {view: text}, fields: [{id, type, label, required, …, condition}]}], consentPageId, …}
 */

/** In the order the builder offers them (services/contracts/forms.json). */
export const FIELD_TYPES = Object.values(FIELD_TYPE);
/** Fields with an answer (a note only shows text). */
export const hasAnswer = (field) => field.type !== FIELD_TYPE.NOTE;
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
    if (!hasAnswer(field)) {
        delete field.required;
        delete field.autocomplete;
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

/** Removes a field — and every condition that looked at it (it would point nowhere). */
export function removeField(definition, id) {
    for (const step of definition.steps) {
        step.fields = step.fields.filter(field => field.id !== id);
        step.fields.forEach(field => {
            if (field.condition?.field === id) {
                delete field.condition;
            }
        });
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
        const fields = (index >= 0 ? step.fields.slice(0, index) : step.fields).filter(hasAnswer);
        if (fields.length) {
            groups.push({ step, fields });
        }
        if (index >= 0) {
            break;
        }
    }
    return groups;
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

/** Count of fields with an answer, for the form list. */
export function answerCount(definition) {
    return allFields(normalize(definition)).filter(hasAnswer).length;
}
