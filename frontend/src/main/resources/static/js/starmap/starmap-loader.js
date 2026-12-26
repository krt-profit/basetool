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
 * Loads the starmap system by system (REQ-MAP-013): the overview first, then one system after the
 * other, the wanted one before the rest. A system that fails leaves the others usable and can be
 * tried again.
 */

/** @import { MapOverview, MapSystemAnswer } from '/js/starmap/starmap-model.js' */

/** @typedef {'waiting' | 'loading' | 'ready' | 'failed'} LoadState */

/**
 * What a loader reads with and tells.
 *
 * @typedef {object} LoaderPorts
 * @property {() => Promise<MapOverview>} readOverview reads the overview
 * @property {(id: string) => Promise<MapSystemAnswer>} readSystem reads one star system
 * @property {(overview: MapOverview) => void} onOverview takes the overview
 * @property {(system: MapSystemAnswer) => void} onSystem takes a star system
 * @property {() => void} onState hears of every change of a loading state
 */

/** The status of a star system the map no longer has. */
const NOT_FOUND = 404;

/** Loads the overview and the star systems, one request at a time. */
export class StarmapLoader {
    /** @param {LoaderPorts} ports what to read with and whom to tell */
    constructor(ports) {
        this.ports = ports;
        /** @type {LoadState} */
        this.overview = 'waiting';
        /** @type {Map<string, LoadState>} */
        this.systems = new Map();
        /** @type {string | null} */
        this.wanted = null;
        this.running = false;
    }

    /** Reads the overview, then every star system; also tries a failed overview again. */
    async start() {
        this.overview = 'loading';
        this.ports.onState();
        try {
            const overview = await this.ports.readOverview();
            this.systems = new Map(overview.systems.map((system) => [system.id, 'waiting']));
            this.overview = 'ready';
            this.ports.onOverview(overview);
        } catch (_e) {
            this.overview = 'failed';
        }
        this.ports.onState();
        await this.run();
    }

    /**
     * Loads a star system before the others that still wait.
     *
     * @param {string | null} id the star system, or null for none
     */
    want(id) {
        this.wanted = id;
    }

    /**
     * Tries a failed star system again.
     *
     * @param {string} id the star system
     * @returns {Promise<void>} settles when nothing waits any more
     */
    retry(id) {
        if (this.systems.get(id) !== 'failed') return Promise.resolve();
        this.systems.set(id, 'waiting');
        this.want(id);
        this.ports.onState();
        return this.run();
    }

    /**
     * Reads star systems again while the map keeps what it shows. One that is gone is taken over as
     * empty.
     *
     * @param {string[]} ids the star systems
     * @returns {Promise<boolean>} whether all of them could be read
     */
    async reread(ids) {
        for (const id of ids) {
            try {
                this.ports.onSystem(await this.ports.readSystem(id));
            } catch (error) {
                if (/** @type {Partial<KrtReadError>} */ (error).status !== NOT_FOUND) return false;
                this.ports.onSystem({ id, checksum: '', objects: [], tones: {} });
            }
        }
        return true;
    }

    /**
     * Lists the star systems in a loading state.
     *
     * @param {LoadState} state the state
     * @returns {string[]} their ids in the order of the overview
     */
    in(state) {
        return [...this.systems].filter(([, is]) => is === state).map(([id]) => id);
    }

    /**
     * Whether every star system is there, so a search that finds nothing may say so.
     *
     * @returns {boolean} true when nothing is missing
     */
    complete() {
        return this.overview === 'ready' && this.in('ready').length === this.systems.size;
    }

    /**
     * Counts star systems as loaded that the page read again by itself, and forgets those that are gone.
     *
     * @param {string[]} present the star systems there are
     * @param {string[]} read those that were read
     */
    adopt(present, read) {
        this.systems = new Map(
            present.map((id) => [
                id,
                read.includes(id) ? 'ready' : (this.systems.get(id) ?? 'waiting'),
            ]),
        );
    }

    /** Loads the waiting star systems until none is left; a second call joins the running one. */
    async run() {
        if (this.running) return;
        this.running = true;
        for (let id = this.next(); id !== null; id = this.next()) await this.load(id);
        this.running = false;
    }

    /**
     * Picks the star system to load next.
     *
     * @returns {string | null} the wanted one while it waits, else the first that waits
     */
    next() {
        const waiting = this.in('waiting');
        if (this.wanted !== null && waiting.includes(this.wanted)) return this.wanted;
        return waiting[0] ?? null;
    }

    /**
     * Loads one star system.
     *
     * @param {string} id the star system
     */
    async load(id) {
        this.systems.set(id, 'loading');
        this.ports.onState();
        try {
            const system = await this.ports.readSystem(id);
            this.systems.set(id, 'ready');
            this.ports.onSystem(system);
        } catch (_e) {
            this.systems.set(id, 'failed');
        }
        this.ports.onState();
    }
}
