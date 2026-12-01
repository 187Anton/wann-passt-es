/*
 * Progressive enhancements for "Wann passt es?".
 * Every feature works without JavaScript; this script only improves usability.
 */
(function () {
    'use strict';

    /**
     * Location search forms carry the current selection in hidden fields.
     * Without JavaScript these hold the last submitted values; here they are
     * updated with the values currently entered in the source form.
     */
    function carryCurrentValues(form) {
        var source = document.getElementById(form.dataset.carryFrom);
        if (!source) {
            return;
        }
        form.addEventListener('submit', function () {
            var hiddenFields = form.querySelectorAll('input[type="hidden"]');
            hiddenFields.forEach(function (hidden) {
                var field = source.elements.namedItem(hidden.name);
                if (field && typeof field.value === 'string') {
                    hidden.value = field.value;
                }
            });
        });
    }

    /**
     * Asks for confirmation before submitting destructive forms. Delegated, so
     * that it also works for content replaced by the live refresh.
     */
    function confirmBeforeSubmit(event) {
        var form = event.target;
        if (form instanceof HTMLFormElement && form.dataset.confirm && !window.confirm(form.dataset.confirm)) {
            event.preventDefault();
            event.stopImmediatePropagation();
        }
    }

    /**
     * Activity selection: the custom name field is only shown while
     * "Eigene Aktivität" is selected, and templates are applied in place
     * (name, activity and weather wishes) instead of reloading the page.
     */
    function enhanceActivityFields(container) {
        var select = container.querySelector('[data-activity-select]');
        var nameField = container.querySelector('[data-custom-name]');
        var nameInput = nameField ? nameField.querySelector('input') : null;
        var form = container.closest('form');
        if (!select || !nameField || !nameInput) {
            return;
        }
        function sync() {
            var custom = select.value === 'CUSTOM';
            nameField.hidden = !custom && !nameField.querySelector('.field-error');
        }
        select.addEventListener('change', function () {
            sync();
            if (select.value === 'CUSTOM') {
                nameInput.focus();
            }
        });
        sync();

        container.querySelectorAll('[data-template-name]').forEach(function (link) {
            link.addEventListener('click', function (event) {
                if (!form) {
                    return;
                }
                event.preventDefault();
                select.value = 'CUSTOM';
                nameInput.value = link.dataset.templateName;
                [['temperaturePreference', link.dataset.templateTemperature],
                    ['windPreference', link.dataset.templateWind],
                    ['precipitationPreference', link.dataset.templatePrecipitation]].forEach(function (pair) {
                    var radio = form.querySelector('input[type="radio"][name="' + pair[0] + '"][value="' + pair[1] + '"]');
                    if (radio) {
                        radio.checked = true;
                    }
                });
                sync();
                var details = link.closest('details');
                if (details) {
                    details.open = false;
                }
                nameInput.focus();
            });
        });
    }

    /** Copy button next to a read-only link field (shown only with JavaScript and clipboard support). */
    function enhanceCopyButton(button) {
        var row = button.closest('.field');
        var source = row ? row.querySelector('[data-copy-source]') : null;
        var status = row ? row.querySelector('[data-copy-status]') : null;
        if (!source || !navigator.clipboard) {
            return;
        }
        button.hidden = false;
        button.addEventListener('click', function () {
            navigator.clipboard.writeText(source.value).then(function () {
                if (status) {
                    status.textContent = 'Link kopiert.';
                }
            }, function () {
                source.select();
            });
        });
    }

    /**
     * Reloads a region of the page periodically (e.g. the participant list of
     * the host) while the page is visible and nobody is interacting with it.
     */
    function refreshPeriodically(region) {
        var seconds = parseInt(region.dataset.refreshSeconds, 10) || 15;
        window.setInterval(function () {
            if (document.hidden || region.contains(document.activeElement) || document.body.classList.contains('is-loading')) {
                return;
            }
            fetch(window.location.href, {credentials: 'same-origin', headers: {'Accept': 'text/html'}})
                .then(function (response) {
                    return response.ok ? response.text() : null;
                })
                .then(function (html) {
                    if (!html) {
                        return;
                    }
                    var fresh = new DOMParser().parseFromString(html, 'text/html').getElementById(region.id);
                    if (fresh && fresh.innerHTML !== region.innerHTML) {
                        region.innerHTML = fresh.innerHTML;
                    }
                })
                .catch(function () {
                    // Offline or server stopped: keep the current list.
                });
        }, seconds * 1000);
    }

    /** Keeps the end date at or after the start date while choosing dates. */
    function linkDateRange(startInput, endInput) {
        function sync() {
            if (startInput.value) {
                endInput.min = startInput.value > startInput.min ? startInput.value : startInput.min;
                if (endInput.value && endInput.value < startInput.value) {
                    endInput.value = startInput.value;
                }
            }
        }
        // Only react to user changes, so values shown with an error message stay untouched.
        startInput.addEventListener('change', sync);
    }

    /** Shows a loading state while a search or evaluation is running (delegated). */
    function showLoadingState(event) {
        var form = event.target;
        if (!(form instanceof HTMLFormElement) || !form.hasAttribute('data-loading-form') || event.defaultPrevented) {
            return;
        }
        var submitter = event.submitter;
        // Only the main button triggers the loading state, not "save profile".
        if (submitter && submitter.hasAttribute('formaction')) {
            return;
        }
        var button = form.querySelector('[data-loading-text]');
        if (!button) {
            return;
        }
        button.dataset.originalText = button.textContent;
        button.setAttribute('aria-busy', 'true');
        button.textContent = button.dataset.loadingText;
        document.body.classList.add('is-loading');
    }

    document.querySelectorAll('form[data-carry-from]').forEach(carryCurrentValues);
    document.addEventListener('submit', confirmBeforeSubmit);
    document.addEventListener('submit', showLoadingState);
    document.querySelectorAll('[data-activity-fields]').forEach(enhanceActivityFields);
    document.querySelectorAll('[data-copy-button]').forEach(enhanceCopyButton);
    document.querySelectorAll('[data-live-region][id]').forEach(refreshPeriodically);

    var startDate = document.getElementById('startDate');
    var endDate = document.getElementById('endDate');
    if (startDate && endDate) {
        linkDateRange(startDate, endDate);
    }

    // Reset the loading state when the page is restored from the back/forward cache.
    window.addEventListener('pageshow', function (event) {
        if (!event.persisted) {
            return;
        }
        document.body.classList.remove('is-loading');
        document.querySelectorAll('[data-loading-text][aria-busy="true"]').forEach(function (button) {
            button.removeAttribute('aria-busy');
            button.textContent = button.dataset.originalText;
        });
    });
}());
