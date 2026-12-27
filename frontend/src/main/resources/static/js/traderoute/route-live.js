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

/** Hears the signals of the route tool: the member's own state and the shared data (REQ-TRADE-183). */

import { krtLiveSync } from '/js/kernel/krt-live-sync.js';

/** The room that announces a new data version (REQ-TRADE-186). */
const DATA_TOPIC = 'traderoutes-data';

/**
 * Hears the member's own room and the one of the data.
 *
 * @param {string | undefined} ownTopic the member's room
 * @param {{ onOwn: (sections: string[]) => void, onResync: () => void, onData: () => void }} hear
 *     what to do with a signal
 * @returns {() => void} leaves both rooms
 */
export function hearRoutes(ownTopic, { onOwn, onResync, onData }) {
    const rooms = [krtLiveSync.subscribe(DATA_TOPIC, { onChanged: onData, onResync: onData })];
    if (ownTopic) {
        rooms.push(krtLiveSync.subscribe(ownTopic, { onChanged: onOwn, onResync }));
    }
    return () => rooms.forEach((room) => room.unsubscribe());
}
