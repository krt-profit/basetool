/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

import { showFormHint } from '/js/kernel/krt-form-hint.js';

/** The hint a goods row renders while its stored input material is hidden. */
const HINT_SELECTOR = '[data-rod-hidden-input]';

/**
 * Whether a row's input control holds the hidden material the page rendered: the option of a
 * plain select carries the marker, and the combobox mirrors it onto its hidden input until another
 * material is picked.
 *
 * @param {Element} control the row's input material select or its combobox's hidden input
 * @returns {boolean} true while the chosen input is the hidden material
 */
function holdsHiddenMaterial(control) {
    if (control instanceof HTMLSelectElement) {
        const option = control.selectedOptions[0];
        return !!option && option.dataset.hiddenMaterial === 'true';
    }
    return control instanceof HTMLElement && control.dataset.hiddenMaterial === 'true';
}

/**
 * Shows a goods row's hidden-material hint while the row still holds that material and ties it to
 * the row's picker field (REQ-REFINERY-030); a row without the hint is left as it is.
 *
 * @param {Element} row the goods row (`.material-entry`)
 */
export function syncHiddenInputHint(row) {
    const hint = row.querySelector(HINT_SELECTOR);
    const control = row.querySelector('[id^="inputMaterialId_"]');
    if (!(hint instanceof HTMLElement) || !control) return;
    const field = row.querySelector('.krt-combobox__input') || control;
    showFormHint(field, hint, holdsHiddenMaterial(control));
}

/**
 * Drops the hidden-material hint from a row cloned as a new, empty goods row.
 *
 * @param {Element} row the cloned row
 */
export function dropHiddenInputHint(row) {
    row.querySelectorAll(HINT_SELECTOR).forEach((hint) => hint.remove());
}
