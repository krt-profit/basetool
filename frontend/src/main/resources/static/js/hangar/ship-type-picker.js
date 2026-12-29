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

import { currentOnlyOption } from '/js/kernel/krt-current-option.js';

/**
 * Wires a ship-type picker (REQ-P4K-022): the manufacturer select filters the ship-type options,
 * and the Fan Kit logo or abbreviation badge of the chosen ship type's manufacturer, else of the
 * chosen manufacturer, is shown. The server renders one hidden mark per manufacturer, keyed by
 * `data-manufacturer-mark-id`. A ship's current type the picker does not offer stays choosable
 * while the manufacturer filter is clear (REQ-P4K-080). Option groups keep their options, and a
 * group the filter empties is left out; a filter that changes the chosen type fires `change`.
 *
 * @param {HTMLSelectElement} manufacturerSelect the manufacturer filter of the picker
 * @param {HTMLSelectElement} shipTypeSelect the ship-type select; its first option is the empty
 *     choice, the others carry `data-manufacturer-id`, directly or inside option groups
 * @param {HTMLElement | null} preview the element holding the server-rendered marks
 * @returns {(shipTypeId: string, shipTypeName?: string, currentData?: Record<string, string>) =>
 *     void} chooses a ship type with the filter cleared, so every type is selectable and the mark
 *     is the chosen type's; an empty id chooses none, and a type the picker does not offer is shown
 *     by its name with `currentData` as its data attributes
 */
export function bindShipTypePicker(manufacturerSelect, shipTypeSelect, preview) {
    const allOptions = Array.from(shipTypeSelect.options);
    const [placeholder] = allOptions;
    const groups = Array.from(shipTypeSelect.querySelectorAll('optgroup')).map((group) => ({
        group,
        options: Array.from(group.querySelectorAll('option')),
    }));
    const loose = allOptions.slice(1).filter((option) => option.parentElement === shipTypeSelect);
    /** @type {HTMLOptionElement | null} */
    let current = null;
    const showMark = () => {
        if (!preview) return;
        const option = shipTypeSelect.selectedOptions[0];
        const chosen =
            (option && option.getAttribute('data-manufacturer-id')) || manufacturerSelect.value;
        /** @type {NodeListOf<HTMLElement>} */ (
            preview.querySelectorAll('[data-manufacturer-mark-id]')
        ).forEach((mark) => {
            mark.hidden = !chosen || mark.getAttribute('data-manufacturer-mark-id') !== chosen;
        });
    };
    /** @param {string} typeId the choice to keep if it survives the filter */
    const filter = (typeId) => {
        const manufacturer = manufacturerSelect.value;
        /** @param {HTMLOptionElement} option */
        const made = (option) =>
            !manufacturer || option.getAttribute('data-manufacturer-id') === manufacturer;
        const shownGroups = groups
            .map(({ group, options }) => {
                group.replaceChildren(...options.filter(made));
                return group;
            })
            .filter((group) => group.childElementCount > 0);
        shipTypeSelect.replaceChildren(
            placeholder,
            ...(current && !manufacturer ? [current] : []),
            ...loose.filter(made),
            ...shownGroups,
        );
        // Rebuilding option groups can select a sibling in a native single-select.
        shipTypeSelect.value = typeId;
        if (shipTypeSelect.selectedIndex < 0) shipTypeSelect.value = '';
        showMark();
    };
    manufacturerSelect.addEventListener('change', () => {
        const before = shipTypeSelect.value;
        filter(before);
        if (shipTypeSelect.value !== before) {
            shipTypeSelect.dispatchEvent(new Event('change'));
        }
    });
    shipTypeSelect.addEventListener('change', showMark);
    showMark();
    return (shipTypeId, shipTypeName = '', currentData = {}) => {
        const option = currentOnlyOption(allOptions, shipTypeId, shipTypeName);
        if (option) {
            Object.entries(currentData).forEach(([key, value]) => {
                if (value) option.dataset[key] = value;
            });
        }
        current = option;
        manufacturerSelect.value = '';
        filter(shipTypeId);
    };
}
