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
 * Changed map objects (REQ-MAP-014): compares the checksums of the star systems with the loaded ones
 * and reads the changed systems again once the member asks for them, all at once.
 */

import { MapRead } from '/js/starmap/starmap-read.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapOverview, MapSystemAnswer } from '/js/starmap/starmap-model.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */

/**
 * What the comparison reads with and tells.
 *
 * @typedef {object} UpdatePorts
 * @property {() => Promise<MapOverview>} readOverview reads the overview
 * @property {(id: string) => Promise<MapSystemAnswer>} readSystem reads one star system
 * @property {() => Map<string, string | null>} known the checksums of the star systems on the page,
 *     null while one is not loaded
 * @property {() => void} onState hears of every change
 * @property {(overview: MapOverview, systems: MapSystemAnswer[]) => void} onApply takes the changed
 *     star systems over
 */

/** The `data-map-retry` value that reads the changed star systems again. */
export const RETRY_UPDATES = 'updates';

/** Finds and fetches what changed. */
export class MapUpdates {
    /** @param {UpdatePorts} ports what to read with and whom to tell */
    constructor(ports) {
        this.ports = ports;
        /** Whether map objects changed again while the changed star systems are read. */
        this.missed = false;
        this.check = new MapRead(ports.readOverview, ports.onState);
        this.changes = new MapRead(
            () => this.collect(),
            () => {
                const { state, answer } = this.changes;
                if (state === 'ready' && answer) {
                    this.check.answer = null;
                    ports.onApply(answer.overview, answer.systems);
                    if (this.missed) this.look();
                }
                ports.onState();
            },
        );
    }

    /** @returns {boolean} whether changed map objects wait for the member */
    get waiting() {
        const { answer } = this.check;
        const { state } = this.changes;
        if (answer === null || state === 'loading' || state === 'failed') return false;
        const present = new Set(answer.systems.map(({ id }) => id));
        const gone = [...this.ports.known().keys()].some((id) => !present.has(id));
        return gone || this.changedIn(answer).length > 0;
    }

    /** @returns {ReadNote[]} what the map says about the reading of the changed star systems */
    get notes() {
        const { news } = this.changes;
        const name = mapText('updates.name');
        return news === null ? [] : [{ name, retry: RETRY_UPDATES, state: news }];
    }

    /** Compares again, because map objects may have changed. */
    look() {
        this.missed = this.changes.state === 'loading';
        this.check.again();
    }

    /** Compares again when the last comparison failed. */
    lookAfterFailure() {
        if (this.check.state === 'failed') this.look();
    }

    /** Reads what changed and hands it over. */
    apply() {
        this.changes.answer = null;
        this.changes.load();
    }

    /**
     * Lists the star systems the page has otherwise or not at all. One that still loads comes with its
     * changes by itself.
     *
     * @param {MapOverview} overview the overview
     * @returns {string[]} their ids
     */
    changedIn({ systems }) {
        const known = this.ports.known();
        return systems
            .filter(({ id, checksum }) => {
                const loaded = known.get(id);
                return loaded !== null && loaded !== checksum;
            })
            .map(({ id }) => id);
    }

    /** @returns {Promise<{ overview: MapOverview, systems: MapSystemAnswer[] }>} what changed */
    async collect() {
        this.missed = false;
        const overview = await this.ports.readOverview();
        const systems = await Promise.all(
            this.changedIn(overview).map((id) => this.ports.readSystem(id)),
        );
        return { overview, systems };
    }
}
