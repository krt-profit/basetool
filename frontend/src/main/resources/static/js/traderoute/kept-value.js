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

/** Keeps values as JSON in a storage of the browser that may refuse. */

/**
 * Reads what is stored under a key.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the storage, which may refuse
 * @param {string} key the key
 * @param {(name: string, value: unknown) => unknown} [taken] says what is taken of each field
 * @returns {any} the stored value, or null for nothing readable
 */
export function readKept(storage, key, taken) {
    try {
        return JSON.parse(storage().getItem(key) || 'null', taken);
    } catch (_ignored) {
        return null;
    }
}

/**
 * Stores a value. A storage that refuses forgets it.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the storage
 * @param {string} key the key
 * @param {unknown} value the value
 * @param {(name: string, value: unknown) => unknown} [kept] says what is stored of each field
 */
export function keep(storage, key, value, kept) {
    try {
        storage().setItem(key, JSON.stringify(value, kept));
    } catch (_ignored) {
        return;
    }
}
