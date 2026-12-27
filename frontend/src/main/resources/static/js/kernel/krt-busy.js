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

/** The loading state of a region that a request fills after the document (REQ-UI-009). */

/**
 * The newest read of each region, which alone ends its loading state.
 *
 * @type {WeakMap<Element, object>}
 */
const newestReads = new WeakMap();

/**
 * Marks a region `aria-busy="true"` until the newest read of it ends, also when that read fails.
 *
 * @template T
 * @param {Element} region what the read fills
 * @param {() => Promise<T>} read reads it
 * @returns {Promise<T>} what the read returns
 */
export async function busyWhile(region, read) {
    const ticket = {};
    newestReads.set(region, ticket);
    region.setAttribute('aria-busy', 'true');
    try {
        return await read();
    } finally {
        if (newestReads.get(region) === ticket) region.setAttribute('aria-busy', 'false');
    }
}
