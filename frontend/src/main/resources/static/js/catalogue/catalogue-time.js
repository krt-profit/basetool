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
 * Formats an ISO timestamp as date and time in the page language, in the browser's time zone.
 *
 * @param {string | null | undefined} iso the timestamp
 * @returns {string} the formatted time, the input when it is unparseable, or an empty string
 */
export function formatTimestamp(iso) {
    if (!iso) return '';
    const d = new Date(iso);
    return Number.isNaN(d.getTime())
        ? iso
        : d.toLocaleString(document.documentElement.lang || undefined);
}

/**
 * Formats an ISO calendar date as a date in the page language; the day is read in UTC, so the
 * browser's time zone never moves it.
 *
 * @param {string | null | undefined} iso the date, `yyyy-mm-dd`
 * @returns {string} the formatted date, the input when it is unparseable, or an empty string
 */
export function formatDate(iso) {
    if (!iso) return '';
    const d = new Date(`${iso}T00:00:00Z`);
    return Number.isNaN(d.getTime())
        ? iso
        : d.toLocaleDateString(document.documentElement.lang || undefined, { timeZone: 'UTC' });
}
