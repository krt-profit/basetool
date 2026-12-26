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

/** What a manager changed in the form of a mission route and the page has not stored yet. */

/**
 * The changed parts of the form. The object that stands for a part changes with every edit of it.
 *
 * @typedef {object} EditedParts
 * @property {object | null} fleet the units that fly and what they fly with
 * @property {object | null} times the stop times
 * @property {string[] | null} pins the terminals whose stops keep their position
 */

/** Tells unsaved changes from what the page stored, part by part. */
export class FormEdits {
    constructor() {
        this.clear();
    }

    /** Forgets every change. */
    clear() {
        /** @type {EditedParts} */
        this.parts = { fleet: null, times: null, pins: null };
    }

    /** @returns {boolean} whether something is changed */
    any() {
        return Object.values(this.parts).some((part) => part !== null);
    }

    /** @returns {EditedParts} the changes up to now */
    upToNow() {
        return { ...this.parts };
    }

    /**
     * Forgets the parts that were stored, except those that changed again meanwhile.
     *
     * @param {Partial<EditedParts>} stored the changes the stored plan holds
     */
    settle(stored) {
        for (const name of /** @type {(keyof EditedParts)[]} */ (Object.keys(stored))) {
            if (this.parts[name] === stored[name]) this.parts[name] = null;
        }
    }
}
