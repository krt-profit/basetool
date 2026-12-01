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
 * Fills the numbered placeholders of a message of the page „Loaner-Matrix": every `{0}`, `{1}` …
 * takes its value verbatim, so a `$&` or `$1` inside a ship or revision name stays as written.
 *
 * @param {string} template the message with `{0}`, `{1}` … placeholders
 * @param {...(string | number)} values the values in placeholder order
 * @returns {string} the filled message
 */
export function formatLoanerMessage(template, ...values) {
    return values.reduce(
        (/** @type {string} */ text, value, index) =>
            text.replaceAll(`{${index}}`, () => String(value)),
        template,
    );
}
