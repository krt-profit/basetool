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

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFormHint } from '/js/kernel/krt-form-hint.js';
import { reportBulkUnitOutcome } from '/js/hangar/ship-unit-change.js';

/**
 * The origin choice of a ship dialog (REQ-HANGAR-017).
 *
 * @typedef {object} OriginField
 * @property {() => void} reset prepares an add: nothing chosen, a choice required
 * @property {(origin: string, locked: boolean) => void} show prepares an edit with the ship's
 *     origin; a locked ship shows PLEDGE fixed, an unknown one nothing chosen
 * @property {(fixed: boolean) => void} fixByType fixes the origin on PLEDGE while a concept type
 *     is chosen; released again, PLEDGE stays chosen and editable
 * @property {() => string | null} read the chosen origin, or null to keep the stored one
 */

/**
 * Wires the origin radios of a ship dialog's form.
 *
 * @param {HTMLFormElement} form the ship form holding the `shipOriginField` fragment
 * @returns {OriginField} the field
 */
export function bindOriginField(form) {
    const radios = Array.from(
        /** @type {NodeListOf<HTMLInputElement>} */ (form.querySelectorAll('input[name="origin"]')),
    );
    const lockedHint = /** @type {HTMLElement | null} */ (
        form.querySelector('[data-origin-locked-hint]')
    );
    const conceptHint = /** @type {HTMLElement | null} */ (
        form.querySelector('[data-origin-concept-hint]')
    );
    const unknownHint = /** @type {HTMLElement | null} */ (
        form.querySelector('[data-origin-unknown-hint]')
    );
    const choice = form.querySelector('[data-origin-field] [data-segmented]');
    let adding = false;
    let locked = false;
    let typeFixed = false;

    /**
     * Ticks one origin.
     *
     * @param {string} chosen the origin to tick, empty for none
     */
    function choose(chosen) {
        radios.forEach((radio) => {
            radio.checked = radio.value === chosen;
        });
    }

    /** Enables the radios and shows the hints for the field's state. */
    function render() {
        const fixed = locked || typeFixed;
        radios.forEach((radio) => {
            radio.disabled = fixed;
            radio.required = adding;
        });
        if (lockedHint) lockedHint.hidden = !locked;
        if (conceptHint && choice) showFormHint(choice, conceptHint, typeFixed);
        if (unknownHint) {
            unknownHint.hidden = adding || fixed || radios.some((radio) => radio.checked);
        }
    }

    return {
        reset() {
            adding = true;
            locked = false;
            typeFixed = false;
            choose('');
            render();
        },
        show(origin, isLocked) {
            adding = false;
            locked = isLocked;
            typeFixed = false;
            let chosen = origin === 'UNKNOWN' ? '' : origin;
            if (isLocked) chosen = 'PLEDGE';
            choose(chosen);
            render();
        },
        fixByType(fixed) {
            if (fixed === typeFixed) return;
            typeFixed = fixed;
            if (fixed) choose('PLEDGE');
            render();
        },
        read() {
            if (typeFixed) return 'PLEDGE';
            const chosen = radios.find((radio) => radio.checked && !radio.disabled);
            return chosen ? chosen.value : null;
        },
    };
}

/**
 * The localized texts of a bulk origin change.
 *
 * @typedef {object} BulkOriginTexts
 * @property {string | undefined} none nothing changed
 * @property {string | undefined} success {0} ships changed
 * @property {string | undefined} partial {0} ships changed, {1} skipped
 * @property {string | undefined} error the change failed
 */

/**
 * Marks the selected ships with one origin in one request, reports the counts and hands over to
 * the page's refresh (REQ-HANGAR-018).
 *
 * @param {object} options the change
 * @param {string} options.url the proxy endpoint
 * @param {string[]} options.shipIds the selected ships
 * @param {string} options.origin PLEDGE or IN_GAME
 * @param {BulkOriginTexts} options.texts the localized texts
 * @param {KrtConflictStrings} options.conflict the page's conflict texts for krtFetch
 * @param {HTMLButtonElement | null} options.button the clicked button, disabled while running
 * @param {() => void} options.onDone runs after a successful change
 * @returns {Promise<unknown>} settles when the request is done
 */
export function bulkChangeOrigin({ url, shipIds, origin, texts, conflict, button, onDone }) {
    if (button) button.disabled = true;
    return krtFetch
        .write({
            method: 'POST',
            url,
            payload: { shipIds, origin },
            toast: false,
            errorMessage: texts.error,
            conflict,
            onSuccess(body) {
                reportBulkUnitOutcome(body, texts);
                onDone();
            },
        })
        .then(() => {
            if (button) button.disabled = false;
        });
}
