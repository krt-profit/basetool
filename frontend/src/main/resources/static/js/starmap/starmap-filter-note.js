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

/** Renders a line of the place list that says what the filters leave out (REQ-MAP-022, REQ-MAP-023). */

import { krtHtml } from '/js/kernel/krt-html.js';

/**
 * Renders a note with the step that brings it in.
 *
 * @param {string} text what is left out
 * @param {string} action what the button says
 * @param {string} step the button's step
 * @returns {KrtHtml} the note
 */
export function filterNote(text, action, step) {
    return krtHtml`<p class="place-facts">${text} <button type="button" class="map-note__action" data-map-filter="${step}">${action}</button></p>`;
}
