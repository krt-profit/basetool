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

/** The path of the P4K corrections page (REQ-P4K-108). */
export const CORRECTIONS_PAGE = '/admin/p4k-corrections';

/**
 * Builds a link to the corrections page that opens on what the query names: `correction` opens a
 * correction by its id; `kind` and `guid` filter to a record, and `create` opens a new correction
 * of it.
 *
 * @param {Record<string, string>} query the query parameters
 * @returns {string} the link
 */
export function correctionsHref(query) {
    return `${CORRECTIONS_PAGE}?${new URLSearchParams(query)}`;
}
