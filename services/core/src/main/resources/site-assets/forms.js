/*
 * Forms with steps or conditions — loaded only on pages with such a form. Without JavaScript every step and every
 * field is shown one below the other and the server checks what applies; with it, steps come one after another
 * (Next/Back, checked by the browser first) and a field with a condition appears only when the earlier answer fits.
 */
(function () {
    'use strict';

    function answer(form, name) {
        var input = form.elements[name];
        if (!input || input.disabled) {
            return '';
        }
        if (input.type === 'checkbox') {
            return input.checked ? 'on' : '';
        }
        return (input.value || '').trim();
    }

    function fits(wrapper, value) {
        var type = wrapper.getAttribute('data-show-type');
        var values = (wrapper.getAttribute('data-show-values') || '').split(' ').filter(Boolean);
        if (type === 'equals' || type === 'in') {
            return values.indexOf(value) >= 0;
        }
        if (type === 'filled') {
            return value !== '';
        }
        // empty answer; an unknown kind (an older page) shows the field rather than hiding it for good
        return type === 'empty' ? value === '' : true;
    }

    // in document order, so a field hidden by its own condition hides what depends on it
    function updateConditions(form) {
        var wrappers = form.querySelectorAll('[data-show-if]');
        for (var index = 0; index < wrappers.length; index++) {
            var wrapper = wrappers[index];
            var shown = fits(wrapper, answer(form, wrapper.getAttribute('data-show-if')));
            wrapper.hidden = !shown;
            var inputs = wrapper.querySelectorAll('input, select, textarea');
            for (var inner = 0; inner < inputs.length; inner++) {
                inputs[inner].disabled = !shown;
                inputs[inner].required = shown && inputs[inner].hasAttribute('data-required');
            }
        }
    }

    function hasVisibleFields(step) {
        var fields = step.querySelectorAll('.cayu-form__field');
        for (var index = 0; index < fields.length; index++) {
            if (!fields[index].hidden) {
                return true;
            }
        }
        return false;
    }

    function setUpSteps(form) {
        var steps = Array.prototype.slice.call(form.querySelectorAll('[data-form-step]'));
        if (steps.length < 2) {
            return;
        }
        var end = form.querySelector('[data-form-end]');
        var progress = document.createElement('p');
        progress.className = 'cayu-form__progress';
        progress.setAttribute('aria-live', 'polite');
        var nav = document.createElement('div');
        nav.className = 'cayu-form__nav';
        var back = document.createElement('button');
        back.type = 'button';
        back.className = 'cayu-button cayu-button--secondary';
        back.textContent = form.getAttribute('data-back');
        var next = document.createElement('button');
        next.type = 'button';
        next.className = 'cayu-button cayu-button--primary';
        next.textContent = form.getAttribute('data-next');
        nav.appendChild(back);
        nav.appendChild(next);
        form.insertBefore(progress, steps[0]);
        form.appendChild(nav);
        var current = 0;

        // steps whose fields are all hidden by conditions are skipped
        function active() {
            return steps.filter(hasVisibleFields);
        }

        function show(index, moveFocus) {
            var shown = active();
            current = Math.max(0, Math.min(index, shown.length - 1));
            steps.forEach(function (step) {
                step.hidden = step !== shown[current];
            });
            var last = current === shown.length - 1;
            end.hidden = !last;
            back.hidden = current === 0;
            next.hidden = last;
            progress.textContent = form.getAttribute('data-progress')
                .replace('%step%', current + 1).replace('%count%', shown.length);
            if (moveFocus) {
                var title = shown[current].querySelector('.cayu-form__step-title');
                var target = title || shown[current].querySelector('input, select, textarea');
                if (target) {
                    target.focus();
                }
            }
        }

        // the browser checks the fields of this step before going on
        function stepValid() {
            var inputs = active()[current].querySelectorAll('input, select, textarea');
            for (var index = 0; index < inputs.length; index++) {
                if (!inputs[index].disabled && !inputs[index].checkValidity()) {
                    inputs[index].reportValidity();
                    return false;
                }
            }
            return true;
        }

        next.addEventListener('click', function () {
            if (stepValid()) {
                show(current + 1, true);
            }
        });
        back.addEventListener('click', function () {
            show(current - 1, true);
        });
        // The browser itself would check the hidden later steps too and then silently do nothing: each step is checked here instead
        form.noValidate = true;
        // Enter in a field of an earlier step goes on instead of sending
        form.addEventListener('submit', function (event) {
            if (current < active().length - 1) {
                event.preventDefault();
                next.click();
            } else if (!stepValid()) {
                event.preventDefault();
            }
        });
        form.addEventListener('change', function () {
            show(active().indexOf(steps.filter(function (step) {
                return !step.hidden;
            })[0]), false);
        });
        show(0, false);
    }

    var forms = document.querySelectorAll('form[data-form]');
    for (var formIndex = 0; formIndex < forms.length; formIndex++) {
        (function (form) {
            updateConditions(form);
            form.addEventListener('input', function () {
                updateConditions(form);
            });
            form.addEventListener('change', function () {
                updateConditions(form);
            });
            setUpSteps(form);
        }(forms[formIndex]));
    }
}());
