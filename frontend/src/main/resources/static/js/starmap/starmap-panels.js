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
 * The two panels beside the map (REQ-MAP-032). Below 1200 px the details stand in place of the list,
 * so the focus moves along when the panel that held it goes away.
 */

import { DETAILS_TITLE } from '/js/starmap/starmap-details-head.js';
import { bindSheet } from '/js/starmap/starmap-sheet.js';

/**
 * The elements the panels stand beside.
 *
 * @typedef {object} PanelParts
 * @property {HTMLElement} page the starmap page
 * @property {HTMLElement} stage the map area
 * @property {HTMLElement} canvas the map, which takes the focus when no row can
 * @property {HTMLElement} list the panel of the place list
 * @property {HTMLElement} details the panel of the details
 */

/** Shows the list or the details. */
export class SidePanels {
    /** @param {PanelParts} parts the elements */
    constructor(parts) {
        this.parts = parts;
        /** @type {string | null} */
        this.opened = null;
        bindSheet(parts.page, parts.list, parts.stage);
        bindSheet(parts.page, parts.details, parts.stage);
    }

    /** @returns {HTMLElement} the panel in front on a narrow page */
    get front() {
        return this.parts.details.hidden ? this.parts.list : this.parts.details;
    }

    /**
     * Shows the details of a place, or the list again.
     *
     * @param {string | null} id the place whose details are rendered, or null for the list
     */
    follow(id) {
        const { canvas, list, details } = this.parts;
        const wasOpen = !details.hidden;
        if (wasOpen === (id !== null)) {
            if (id !== null) this.opened = id;
            return;
        }
        const active = document.activeElement;
        const held = active !== null && (wasOpen ? details : list).contains(active);
        details.hidden = wasOpen;
        if (!wasOpen) {
            this.opened = id;
            if (held && list.offsetParent === null) document.getElementById(DETAILS_TITLE)?.focus();
        } else if (held) {
            const row = [...list.querySelectorAll('button')].find(
                (button) => button.dataset.mapId === this.opened,
            );
            (row && row.offsetParent !== null ? row : canvas).focus();
        }
    }
}
