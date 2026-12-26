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

/** The list of a mission's routes, in which the opened plan never leaves the page (REQ-TRADE-112). */

import { patchHtml } from '/js/kernel/krt-patch.js';
import { routeTile } from '/js/traderoute/mission-route-tile.js';

/** @typedef {ApiDto<'MissionRouteSummary'>} MissionRoute */

/** What moves a route, unless its position keeps it from moving that way. */
const MOVER = '[data-mission-move]:not(:disabled)';

/**
 * Builds the tile of a route.
 *
 * @param {string} routeId the route
 * @returns {HTMLElement} the empty tile
 */
function createTile(routeId) {
    const tile = document.createElement('li');
    tile.className = 'card mission-route';
    tile.dataset.missionRoute = routeId;
    return tile;
}

/** Draws the tiles in place. */
export class MissionRouteList {
    /**
     * @param {HTMLElement} element the list
     * @param {string} missionId the mission
     */
    constructor(element, missionId) {
        this.element = element;
        this.missionId = missionId;
        /** @type {Map<string, HTMLElement>} */
        this.tiles = new Map();
    }

    /**
     * Draws the routes in their order.
     *
     * @param {MissionRoute[]} routes the routes
     * @param {boolean} manageable whether the member may move them
     * @param {{ routeId: string, box: HTMLElement } | null} opened the opened route with its plan
     * @param {(routeId: string) => KrtHtml | null} noticeOf renders what the page has to say about the flight of
     *     a route whose plan is closed
     */
    draw(routes, manageable, opened, noticeOf) {
        const held = /** @type {HTMLButtonElement | null} */ (document.activeElement);
        const used = this.element.contains(held) ? held : null;
        const { tiles } = this;
        this.tiles = new Map(routes.map(({ id = '' }) => [id, tiles.get(id) ?? createTile(id)]));
        this.arrange([...this.tiles.values()], this.tiles.get(opened?.routeId ?? ''));
        for (const [index, route] of routes.entries()) {
            const { id = '' } = route;
            const tile = /** @type {HTMLElement} */ (this.tiles.get(id));
            const open = id === opened?.routeId;
            const { missionId } = this;
            const notice = open ? null : noticeOf(id);
            const shown = { index, count: routes.length, manageable, open, missionId, notice };
            patchHtml(tile, routeTile(route, shown));
            const place = tile.querySelector('[data-mission-plan]');
            if (open && !place?.contains(opened.box)) place?.append(opened.box);
        }
        if (used) this.keepFocus(used);
    }

    /**
     * Puts the tiles in their order. The opened one stays where it is and the others move around it.
     *
     * @param {HTMLElement[]} tiles the tiles in their order
     * @param {HTMLElement | undefined} opened the opened one
     */
    arrange(tiles, opened) {
        const shown = [...this.element.children];
        for (const tile of shown) {
            if (!tiles.includes(/** @type {HTMLElement} */ (tile))) tile.remove();
        }
        if (tiles.every((tile, index) => tile === this.element.children[index])) return;
        const fixed = opened && this.element.contains(opened) ? tiles.indexOf(opened) : -1;
        for (const [index, tile] of tiles.entries()) {
            if (index < fixed) opened?.before(tile);
            if (index > fixed) this.element.append(tile);
        }
    }

    /**
     * Gives the focus back to a control that moved with its tile. For a button that can no longer
     * move its route that way the other one takes it.
     *
     * @param {HTMLButtonElement} used the control that had the focus
     */
    keepFocus(used) {
        if (!this.element.contains(used)) return;
        if (used.disabled) {
            const tile = used.closest('[data-mission-route]');
            /** @type {HTMLElement | null | undefined} */ (tile?.querySelector(MOVER))?.focus();
        } else if (document.activeElement !== used) used.focus();
    }
}
