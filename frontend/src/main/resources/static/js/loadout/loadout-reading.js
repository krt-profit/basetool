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

/**
 * The switches of a loadout on view for someone who cannot edit it (REQ-LOADOUT-035): only the
 * slots with another part than the factory one, and the comparison with the default loadout. The
 * server renders both off, so what the reader chose stays on the container.
 */

/** The class each switch puts on the container, by the switch's id. */
const SWITCHES = {
    'loadout-only-deviations': 'lo-only-deviations',
    'loadout-compare-default': 'lo-compare',
};

/**
 * Wires the switches inside a container whose content is rendered anew.
 *
 * @param {HTMLElement} container the container
 * @returns {{ reset(): void }} turns both off again
 */
export function initReading(container) {
    /** Shows the switches as the reader left them. */
    function apply() {
        Object.entries(SWITCHES).forEach(([id, chosen]) => {
            const input = document.getElementById(id);
            if (input instanceof HTMLInputElement) {
                input.checked = container.classList.contains(chosen);
            }
        });
    }

    container.addEventListener('change', (event) => {
        const input = event.target;
        if (!(input instanceof HTMLInputElement)) return;
        const chosen = SWITCHES[/** @type {keyof typeof SWITCHES} */ (input.id)];
        if (chosen) container.classList.toggle(chosen, input.checked);
    });
    document.addEventListener('krt:swapped', apply);
    return {
        reset() {
            container.classList.remove(...Object.values(SWITCHES));
            apply();
        },
    };
}
