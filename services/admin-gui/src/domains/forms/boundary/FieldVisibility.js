import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { CONDITION } from '../../../shared/contracts.js';
import { anyText } from '../entity/FormBuilder.js';
import { conditionTargets, conditionTypesFor, findField, newCondition } from '../entity/FormModel.js';
import { conditionChanged, conditionValueChosen, conditionValueTicked } from '../entity/FormBuilderSlice.js';

/** The answers of a choice the condition compares with: one ("is"), or ticked ("is one of"). */
function conditionValues(field, condition, trigger, view) {
    const optionText = (option) => anyText(option.label, view) || option.value;
    switch (condition.type) {
        case CONDITION.EQUALS:
            return html`
                <select class="pf-input pf-input--select pf-input--small" aria-label="${get('forms.builder.conditionValue')}"
                    @change="${(event) => store.dispatch(conditionValueChosen({ id: field.id, value: event.target.value }))}">
                    ${trigger.options.map(option => html`<option value="${option.value}" ?selected="${option.value === condition.value}">${optionText(option)}</option>`)}
                </select>`;
        case CONDITION.IN:
            return html`
                <div class="pf-condition-values" role="group" aria-label="${get('forms.builder.conditionValue')}">
                    ${trigger.options.map(option => html`
                        <label class="pf-label pf-label--checkbox">
                            <input type="checkbox" .checked="${(condition.values ?? []).includes(option.value)}"
                                @change="${(event) => store.dispatch(conditionValueTicked({ id: field.id, value: option.value, ticked: event.target.checked }))}">
                            ${optionText(option)}
                        </label>`)}
                </div>`;
        case CONDITION.FILLED:
        case CONDITION.EMPTY:
            // filled or empty: no answer to compare with
            return '';
    }
}

/** "Immer sichtbar" or "Nur wenn …" for a field: field, kind of condition, answer(s). */
export function fieldVisibility(definition, field, view) {
    const groups = conditionTargets(definition, field.id);
    const condition = field.condition;
    const trigger = condition ? findField(definition, condition.field) : null;
    const name = `cayu-fb-visibility-${field.id}`;
    const changeTo = (changed) => store.dispatch(conditionChanged({ id: field.id, condition: changed }));
    return html`
        <fieldset class="pf-condition-section">
            <legend class="pf-condition-section__title">${get('forms.builder.visibility')}</legend>
            <label class="pf-condition-radio">
                <input type="radio" name="${name}" .checked="${!condition}" @change="${() => changeTo(null)}">
                ${get('forms.builder.alwaysVisible')}
            </label>
            <label class="pf-condition-radio">
                <input type="radio" name="${name}" .checked="${Boolean(condition)}" ?disabled="${!groups.length}"
                    @change="${() => changeTo(newCondition(groups[0].fields[0]))}">
                ${get('forms.builder.onlyWhen')}
            </label>
            ${!groups.length ? html`<span class="pf-hint pf-hint--small">${get('forms.builder.noConditionFields')}</span>` : ''}
            ${condition && trigger ? html`
                <div class="pf-condition-details">
                    <select class="pf-input pf-input--select pf-input--small" aria-label="${get('forms.builder.conditionField')}"
                        @change="${(event) => changeTo(newCondition(findField(definition, event.target.value)))}">
                        ${groups.map(group => html`
                            <optgroup label="${anyText(group.step.title, view) || get('forms.builder.untitledStep')}">
                                ${group.fields.map(choice => html`<option value="${choice.id}" ?selected="${choice.id === condition.field}">${anyText(choice.label, view) || get(`forms.types.${choice.type}`)}</option>`)}
                            </optgroup>`)}
                    </select>
                    <select class="pf-input pf-input--select pf-input--small" aria-label="${get('forms.builder.conditionType')}"
                        @change="${(event) => changeTo(newCondition(trigger, event.target.value))}">
                        ${conditionTypesFor(trigger).map(type => html`<option value="${type}" ?selected="${type === condition.type}">${get(`forms.builder.conditionTypes.${type}`)}</option>`)}
                    </select>
                    ${conditionValues(field, condition, trigger, view)}
                </div>` : ''}
        </fieldset>`;
}
