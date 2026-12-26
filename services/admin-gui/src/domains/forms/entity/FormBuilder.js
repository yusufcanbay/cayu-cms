import { CONDITION } from '../../../shared/contracts.js';
import { findField } from './FormModel.js';

/** What the settings on the right show besides a field: the form itself, or the step shown. */
export const FORM = '__form__';
export const STEP = '__step__';

/** Text in the language being edited. */
export const textIn = (texts, view) => texts?.[view] ?? '';

/** Text in the language being edited; else, greyed in the preview, the first there is. */
export const anyText = (texts, view) => textIn(texts, view) || Object.values(texts ?? {})[0] || '';

/**
 * What holds a text being edited: the form ({}), a step ({ step }), a field ({ field }) or an option of a field
 * ({ field, option: its index }).
 */
export function textHolder(definition, target) {
    if (target.field !== undefined) {
        const field = findField(definition, target.field);
        return target.option === undefined ? field : field.options[target.option];
    }
    if (target.step !== undefined) {
        return definition.steps.find(step => step.id === target.step);
    }
    return definition;
}

/** Puts a text of one language into its holder; an empty one is left out (the website then shows another language). */
export function putText(holder, key, view, value) {
    holder[key] = holder[key] ?? {};
    if (value.trim()) {
        holder[key][view] = value;
    } else {
        delete holder[key][view];
    }
}

/** The step shown: the one chosen, else the first. */
export const activeStep = (definition, activeStepId) => definition.steps.find(step => step.id === activeStepId) ?? definition.steps[0];

/** The step a field is in, and its place there. */
export function placeOf(definition, field) {
    const step = definition.steps.find(candidate => candidate.fields.some(other => other.id === field.id));
    return { step, index: step.fields.findIndex(other => other.id === field.id) };
}

/** Another step shown: a chosen field of the old step is no longer in view, so its settings make way for the step's. */
export function selectionInStep(definition, selected, step) {
    const field = findField(definition, selected);
    if (field && !step.fields.some(other => other.id === field.id)) {
        return STEP;
    }
    return selected;
}

/** "Nur wenn Anliegen ist Termin": the text key and its values for the condition of a field. */
export function conditionLabel(definition, field, view) {
    const condition = field.condition;
    const trigger = findField(definition, condition.field);
    const name = anyText(trigger?.label, view) || condition.field;
    const optionText = (value) => anyText(trigger?.options?.find(option => option.value === value)?.label, view) || value;
    let values;
    if (condition.type === CONDITION.IN) {
        values = (condition.values ?? []).map(optionText).join(', ');
    } else {
        values = optionText(condition.value);
    }
    return { key: `forms.builder.conditionShort.${condition.type}`, values: { field: name, values } };
}

/**
 * Why the form was not saved (errorInfo): somebody else changed it meanwhile, the field the server named, when there is a text for it, else the general
 * hint. translate: get of the texts, "[key]" for a text missing.
 */
export function saveErrorKey(info, translate) {
    if (info.code === 'versionConflict') {
        return 'forms.versionConflict';
    }
    const detail = info.details?.field;
    if (info.code === 'form.invalid' && detail) {
        const key = `forms.invalidDetail.${detail}`;
        if (!translate(key).startsWith('[')) {
            return key;
        }
    }
    return 'forms.invalid';
}

/** The most a text field may take (also the server's limit), and the least. */
export const MAX_LENGTH_LIMIT = 10000;
export const MIN_LENGTH = 1;

/** A typed maximum length within its limits; nothing or not a number counts as the least. */
export const clampMaxLength = (typed) => Math.max(MIN_LENGTH, Math.min(MAX_LENGTH_LIMIT, Number(typed) || MIN_LENGTH));
