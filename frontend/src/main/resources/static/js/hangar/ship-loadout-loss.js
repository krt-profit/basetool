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

/** What a write to a ship does to its loadouts, named before the member confirms (REQ-LOADOUT-019). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { formatMessage } from '/js/hangar/ship-unit-change.js';

/**
 * @typedef {{ ofShip: number, total: number }} LoadoutCounts
 */

/**
 * Counts the loadouts of a ship and of the whole hangar.
 *
 * @param {string} [shipId] the ship, none for the whole hangar alone
 * @returns {Promise<LoadoutCounts | null>} the numbers, or null when they cannot be read
 */
export async function countLoadouts(shipId) {
    const query = shipId ? `?shipId=${encodeURIComponent(shipId)}` : '';
    try {
        return await krtFetch.getJson(`/hangar/loadout-counts${query}`);
    } catch (_) {
        return null;
    }
}

/**
 * Names the loadouts that go, and nothing when there are none.
 *
 * @param {HTMLElement | null} hint the line of the confirmation, which carries its texts
 * @param {number | null} count how many go, or null when it is not known
 */
export function showLoadoutLoss(hint, count) {
    if (!hint) return;
    hint.hidden = count === 0;
    if (count === 0) return;
    const { one = '', many = '', unknown = '' } = hint.dataset;
    if (count === null) hint.textContent = unknown;
    else hint.textContent = count === 1 ? one : formatMessage(many, [count]);
}

/**
 * Reads the ship an address of the hangar writes to.
 *
 * @param {string | null} action the address, `/hangar/<id>/update` or `/hangar/<id>/delete`
 * @returns {string} the ship's id, empty when the address names none
 */
export function shipIdOf(action) {
    return /\/hangar\/([^/]+)\/(?:update|delete)$/.exec(action || '')?.[1] || '';
}
