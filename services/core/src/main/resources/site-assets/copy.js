/*
 * The buttons that copy a text (the IBAN of a donation block) — loaded only on pages with one. Without JavaScript, or where the browser has no
 * clipboard (a website without HTTPS), they stay hidden: the text beside them can be marked and copied by hand.
 */
(function () {
    'use strict';

    function prepare(button) {
        // beside the button, read out by screen readers when it changes
        var status = button.parentElement.querySelector('[data-copy-status]');
        button.addEventListener('click', function () {
            navigator.clipboard.writeText(button.getAttribute('data-copy')).then(function () {
                status.textContent = button.getAttribute('data-copied');
            }, function () {
                // the browser did not allow it
                status.textContent = button.getAttribute('data-not-copied');
            });
        });
        button.hidden = false;
    }

    if (navigator.clipboard) {
        document.querySelectorAll('[data-copy]').forEach(prepare);
    }
}());
