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

/**
 * Wires the concept-ship rule of a ship dialog (REQ-HANGAR-017): while the chosen type is a
 * concept ship, the dialog shows the hint with the type's status chip, tied to the select as its
 * description, offers no fitted switch and fixes the origin on PLEDGE. A chosen option marks a
 * concept ship with `data-concept-ship="true"`
 * and names its status in `data-type-status` and the loaners it grants in `data-loaners`, which
 * the hint's `[data-concept-grants]` shows (REQ-HANGAR-042).
 *
 * @param {object} options the dialog's parts
 * @param {HTMLSelectElement} options.typeSelect the ship-type select
 * @param {HTMLElement | null} options.hint the hint holding one chip per status,
 *     `[data-type-status-chip]`
 * @param {HTMLElement | null} options.fittedRow the row of the fitted switch
 * @param {HTMLInputElement | null} options.fitted the fitted switch
 * @param {{ fixByType: (fixed: boolean) => void }} options.originField the dialog's origin choice
 * @returns {() => void} applies the rule for the type chosen now; the select's `change` applies it
 *     too
 */
export function bindConceptShipType({ typeSelect, hint, fittedRow, fitted, originField }) {
    const chips = hint
        ? Array.from(
              /** @type {NodeListOf<HTMLElement>} */ (
                  hint.querySelectorAll('[data-type-status-chip]')
              ),
          )
        : [];
    const grants = hint
        ? /** @type {HTMLElement | null} */ (hint.querySelector('[data-concept-grants]'))
        : null;
    const sync = () => {
        const option = typeSelect.selectedOptions[0];
        const concept = Boolean(option) && option.dataset.conceptShip === 'true';
        const status = concept ? option.dataset.typeStatus || '' : '';
        if (hint) showFormHint(typeSelect, hint, concept);
        chips.forEach((chip) => {
            chip.hidden = chip.dataset.typeStatusChip !== status;
        });
        if (grants) {
            const loaners = concept ? option.dataset.loaners || '' : '';
            grants.textContent = loaners
                ? String(grants.dataset.template || '').replace('{0}', loaners)
                : '';
            grants.hidden = !loaners;
        }
        if (fittedRow) fittedRow.hidden = concept;
        if (fitted && concept) fitted.checked = false;
        originField.fixByType(concept);
    };
    typeSelect.addEventListener('change', sync);
    return sync;
}
