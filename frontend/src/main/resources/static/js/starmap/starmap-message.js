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

/** Says on the map what happened, some of it with a way back (REQ-MAP-019, REQ-MAP-033). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** The message, which stays until the member's next step. */
export class MapMessage {
    /**
     * @param {HTMLElement} region the live region it stands in
     * @param {HTMLElement} map the area of the map, which takes the keyboard focus of a button that is
     *     gone
     */
    constructor(region, map) {
        this.region = region;
        this.map = map;
        /**
         * Takes back what the shown message tells.
         *
         * @type {(() => void) | null}
         */
        this.undo = null;
        region.addEventListener('click', (event) => {
            const { undo } = this;
            if (!undo || !(/** @type {Element} */ (event.target).closest('[data-map-undo]')))
                return;
            this.clear();
            undo();
        });
    }

    /**
     * Shows a message.
     *
     * @param {string} text what happened
     * @param {(() => void) | null} [undo] takes it back, or null when nothing can
     */
    show(text, undo = null) {
        const back = krtHtml` <button type="button" class="map-note__action" data-map-undo>${mapText('undo')}</button>`;
        updateRegion(
            this.region,
            krtHtml`<p class="map-note">${text}${undo === null ? '' : back}</p>`,
            { onShown: () => (this.undo = undo) },
        );
    }

    /** Takes the message away. */
    clear() {
        updateRegion(this.region, krtHtml``, {
            nameHeir: () => this.map,
            onShown: () => (this.undo = null),
        });
    }
}
