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

/** Reads the texts the starmap page provides in `krtMapI18n`. */

import { krtI18nText } from '/js/kernel/krt-i18n.js';

/**
 * Reads a text and fills its placeholder.
 *
 * @param {string} key the text's name in `krtMapI18n`
 * @param {string | number} [value] what stands for `{0}`
 * @returns {string} the text
 */
export function mapText(key, value) {
    const text = krtI18nText((window.krtMapI18n || {})[key], `krtMapI18n.${key}`);
    return value === undefined ? text : text.replace('{0}', () => String(value));
}

/**
 * Reads the text for a number of things.
 *
 * @param {string} one the name of the text for a single one
 * @param {string} many the name of the text for any other number
 * @param {number} count how many
 * @returns {string} the text
 */
export function countText(one, many, count) {
    return count === 1 ? mapText(one) : mapText(many, count);
}
