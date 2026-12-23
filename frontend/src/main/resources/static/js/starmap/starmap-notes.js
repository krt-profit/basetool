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

/** Shows on the map which systems still load and which failed (REQ-MAP-013). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { missingText } from '/js/starmap/starmap-list.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { LoadState, StarmapLoader } from '/js/starmap/starmap-loader.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/** The `data-map-retry` value that stands for the overview. */
export const RETRY_ALL = 'all';

/** The `data-map-retry` value that stands for the 3D drawing. */
export const RETRY_GLOBE = 'globe';

/**
 * Renders the notice of something that failed to load.
 *
 * @param {string | null} name the system, or null for the whole map
 * @param {string} retry what the action tries again
 * @returns {KrtHtml} the notice
 */
function failureNote(name, retry) {
    return krtHtml`<p class="alert alert-danger map-note">${missingText(
        name,
        true,
    )} <button type="button" class="map-note__action" data-map-retry="${retry}">${mapText(
        'retry',
    )}</button></p>`;
}

/**
 * Renders the notice of something that still loads.
 *
 * @param {string | null} name what loads, or null for the whole map
 * @returns {KrtHtml} the notice
 */
function loadingNote(name) {
    return krtHtml`<p class="map-note"><span class="krt-spinner" aria-hidden="true"></span>${missingText(
        name,
        false,
    )}</p>`;
}

/**
 * Shows the loading states.
 *
 * @param {{ status: HTMLElement, alerts: HTMLElement }} regions the live regions for what loads and
 *     for what failed
 * @param {StarmapLoader} loader the loading states
 * @param {StarmapModel} model the names of the systems
 * @param {LoadState} globe the loading state of the 3D drawing
 */
export function renderNotes(regions, loader, model, globe) {
    const nameOf = (/** @type {string} */ id) => model.systems.get(id)?.name ?? '';
    /** @type {(string | null)[]} */
    const loading =
        loader.overview === 'loading' ? [null] : loader.in('loading').slice(0, 1).map(nameOf);
    if (globe === 'loading') loading.push(mapText('globe'));
    updateRegion(regions.status, krtHtml`${loading.map(loadingNote)}`);
    const failed = loader.overview === 'failed' ? [RETRY_ALL] : loader.in('failed');
    updateRegion(
        regions.alerts,
        krtHtml`${failed.map((id) => failureNote(id === RETRY_ALL ? null : nameOf(id), id))}${
            globe === 'failed' ? failureNote(mapText('globe'), RETRY_GLOBE) : ''
        }`,
    );
}
