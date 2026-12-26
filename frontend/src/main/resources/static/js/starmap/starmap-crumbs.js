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

/** Writes the path to the level on screen (REQ-MAP-027). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * Renders the breadcrumb.
 *
 * @param {HTMLElement} target the list of steps
 * @param {StarmapModel} model the loaded objects
 * @param {string | null} focus the level on screen, or null for the overview
 */
export function renderCrumbs(target, model, focus) {
    const steps = [{ id: '', name: mapText('overview') }, ...model.pathTo(focus)];
    const entries = steps.map(
        ({ id, name }, index) =>
            krtHtml`<li><button type="button" class="map-crumbs__step" data-map-level="${id}"${
                index === steps.length - 1 ? krtHtml` aria-current="true"` : ''
            }>${name}</button></li>`,
    );
    updateRegion(target, krtHtml`${entries}`);
}
