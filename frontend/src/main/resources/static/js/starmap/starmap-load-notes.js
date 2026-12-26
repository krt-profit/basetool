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
 * Says that a part of the details is being read or could not be. A button that was pressed for it
 * stays while it is read, so the keyboard focus has a place (REQ-MAP-015).
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { mapText } from '/js/starmap/starmap-text.js';

/**
 * Renders that something is being read.
 *
 * @param {KrtHtml | null} [pressed] the data attribute of the button that asked for it, or null when
 *     no button did
 * @returns {KrtHtml} the note
 */
export function waitNote(pressed = null) {
    const text = krtHtml`<span class="krt-spinner" aria-hidden="true"></span> ${mapText('details.loading')}`;
    return pressed === null
        ? krtHtml`<p class="empty-state">${text}</p>`
        : krtHtml`<div class="empty-state"><button type="button" class="btn btn-ghost" aria-disabled="true" ${pressed}>${text}</button></div>`;
}

/**
 * Renders that what stands on screen could not be read again, with the button that tries again.
 *
 * @param {KrtHtml} action the data attribute of the button
 * @param {boolean} pressed whether the button was pressed and is waiting
 * @returns {KrtHtml} the note
 */
export function staleNote(action, pressed) {
    const button = pressed
        ? krtHtml`<button type="button" class="map-note__action" aria-disabled="true" ${action}><span class="krt-spinner" aria-hidden="true"></span> ${mapText('details.loading')}</button>`
        : krtHtml`<button type="button" class="map-note__action" ${action}>${mapText('retry')}</button>`;
    return krtHtml`<p class="alert alert-danger map-note">${mapText('details.stale')} ${button}</p>`;
}

/**
 * Renders that something could not be read, with the button that tries again.
 *
 * @param {KrtHtml} action the data attribute of the button
 * @returns {KrtHtml} the note
 */
export function retryNote(action) {
    return krtHtml`<div class="empty-state"><p>${mapText('details.failed')}</p><button type="button" class="btn btn-ghost" ${action}>${mapText('retry')}</button></div>`;
}
