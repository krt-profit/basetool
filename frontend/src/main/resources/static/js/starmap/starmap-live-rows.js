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
 * Rows that are read again while a member looks at them (REQ-MAP-014): they stay where they are, and a
 * value that changed stands out for a moment.
 */

/** @typedef {string | number | null | undefined} LiveValue */

/**
 * A row with what changed in it.
 *
 * @template T
 * @typedef {object} LiveRow
 * @property {T} row the row
 * @property {boolean[]} changed for each of its values whether it just changed
 */

/** How long a changed value stands out, in milliseconds. */
const SHOWN_FOR = 3_000;

/** The class of a value that just changed. */
export const UPDATED = ' is-updated';

/** Remembers the order and the values of the rows on screen. */
export class LiveRows {
    /** @param {() => void} onSettled hears that the values no longer stand out */
    constructor(onSettled) {
        this.onSettled = onSettled;
        /** @type {Map<string, LiveValue[]>} */
        this.values = new Map();
        /** @type {Map<string, boolean[]>} */
        this.changed = new Map();
        this.timer = 0;
    }

    /** Starts over, because the list was opened anew. */
    forget() {
        window.clearTimeout(this.timer);
        this.values = new Map();
        this.changed = new Map();
    }

    /**
     * Arranges rows: those the member saw keep their order, new ones follow in theirs.
     *
     * @template T
     * @param {T[]} rows the rows as they were read
     * @param {(row: T, index: number) => string} idOf names a row
     * @param {(row: T) => LiveValue[]} valuesOf lists the values of a row
     * @returns {LiveRow<T>[]} the rows in the order to show
     */
    arrange(rows, idOf, valuesOf) {
        const read = new Map(rows.map((row, index) => [idOf(row, index), row]));
        const known = [...this.values.keys()].filter((id) => read.has(id));
        const order = [...new Set([...known, ...read.keys()])];
        const values = new Map(order.map((id) => [id, valuesOf(/** @type {T} */ (read.get(id)))]));
        this.compare(values);
        this.values = values;
        return order.map((id) => ({
            row: /** @type {T} */ (read.get(id)),
            changed: this.changed.get(id) ?? [],
        }));
    }

    /**
     * Lets the values stand out that differ from those on screen.
     *
     * @param {Map<string, LiveValue[]>} values the new values
     */
    compare(values) {
        let found = false;
        for (const [id, now] of values) {
            const before = this.values.get(id);
            const differs = now.map((value, at) => before !== undefined && before[at] !== value);
            if (!differs.includes(true)) continue;
            const marked = this.changed.get(id) ?? [];
            this.changed.set(
                id,
                differs.map((is, at) => is || marked[at] === true),
            );
            found = true;
        }
        if (!found) return;
        window.clearTimeout(this.timer);
        this.timer = window.setTimeout(() => {
            this.changed = new Map();
            this.onSettled();
        }, SHOWN_FOR);
    }
}
