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

/** Hears in the live-sync rooms what others changed (REQ-MAP-014, REQ-FE-010). */

import { krtLiveSync } from '/js/kernel/krt-live-sync.js';

/** How long a change waits for further ones, in milliseconds; at random up to twice as long. */
const GATHER = 1_500;

/**
 * Joins a room. After a lost connection everything is read again.
 *
 * @param {string} topic the room
 * @param {Record<string, () => void>} reads what to read again by section of the room
 * @returns {() => void} leaves the room
 */
export function joinRoom(topic, reads) {
    /** @type {Set<string>} */
    const due = new Set();
    let timer = 0;
    const run = () => {
        timer = 0;
        const sections = [...due];
        due.clear();
        sections.forEach((section) => reads[section]());
    };
    const want = (/** @type {string[]} */ sections) => {
        sections.filter((section) => Object.hasOwn(reads, section)).forEach((one) => due.add(one));
        if (due.size === 0 || timer !== 0) return;
        timer = window.setTimeout(run, GATHER * (1 + Math.random()));
    };
    const subscription = krtLiveSync.subscribe(topic, {
        onChanged: want,
        onResync: () => want(Object.keys(reads)),
    });
    return () => {
        window.clearTimeout(timer);
        subscription.unsubscribe();
    };
}
