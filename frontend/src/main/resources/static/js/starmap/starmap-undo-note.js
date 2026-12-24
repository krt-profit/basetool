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

/** Says on the map what was changed and takes it back (REQ-MAP-019). It stays until the next step. */

import { krtHtml } from '/js/kernel/krt-html.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** The note. */
export class UndoNote {
    /** @param {HTMLElement} region the live region it stands in */
    constructor(region) {
        this.region = region;
        /** @type {(() => void) | null} */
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
     * Shows the note.
     *
     * @param {string} text what was changed
     * @param {() => void} undo takes it back
     */
    show(text, undo) {
        this.undo = undo;
        updateRegion(
            this.region,
            krtHtml`<p class="map-note">${text} <button type="button" class="map-note__action" data-map-undo>${mapText('undo')}</button></p>`,
        );
    }

    /** Takes the note away. */
    clear() {
        this.undo = null;
        updateRegion(this.region, krtHtml``);
    }
}
