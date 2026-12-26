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
 * What another part of the app adds to the map page (ADR-0483). It registers before the page starts,
 * gets what the map can do, and answers for its own part of the panel and the address. The map does
 * not know who adds what.
 */

import { mapStarters } from '/js/kernel/krt-map-extensions.js';

/** @import { joinRoom } from '/js/starmap/starmap-live-rooms.js' */
/** @import { DetailsAddition } from '/js/starmap/starmap-additions.js' */
/** @import { MapLayer } from '/js/starmap/starmap-layers.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { MapRead } from '/js/starmap/starmap-read.js' */
/** @import { updateRegion } from '/js/starmap/starmap-region.js' */

/**
 * What the map can do for an extension.
 *
 * @typedef {object} MapPort
 * @property {StarmapModel} model the loaded objects
 * @property {(layer: MapLayer) => void} addLayer adds a layer
 * @property {(addition: DetailsAddition) => void} addDetails adds to the details of a place
 * @property {() => boolean} complete whether every star system is loaded
 * @property {() => boolean} measuring whether a measurement runs
 * @property {() => void} endMeasuring ends the measurement
 * @property {(level: string | null) => void} enter goes to a star system, or to the overview for null,
 *     without a step of the member
 * @property {(id: string) => void} open opens a system or body, or chooses a star or place
 * @property {(id: string) => void} look brings an object into view without choosing it
 * @property {(text: string) => void} show shows a message until the member's next step
 * @property {(text: string) => void} say says something to a screen reader
 * @property {() => void} focus gives the area of the map the keyboard focus, where Enter does nothing
 * @property {() => void} render renders the page
 * @property {typeof updateRegion} write writes a part of the page that follows its state
 * @property {typeof joinRoom} join joins a live-sync room
 * @property {<T>(read: () => Promise<T>, onState: () => void) => MapRead<T>} reading makes a reading that
 *     keeps its answer while it is read again
 */

/**
 * What an extension answers for.
 *
 * @typedef {object} MapExtension
 * @property {(params: URLSearchParams, returning: boolean) => void} arrive takes over what an address
 *     says, at the start and, `returning`, when the member goes back or forward
 * @property {Record<string, string>} address what it keeps in the address
 * @property {string | null} heading what the grip of the sheet says, or null to leave it to the map
 * @property {ReadNote[]} notes what it reads
 * @property {(what: string) => boolean} retry reads something again; false when it is not its own
 * @property {() => void} moved hears of a step of the member
 * @property {() => void} measured hears that the member starts a measurement, which is a
 *     step as well
 * @property {() => void} render renders its part of the page
 */

/** The extensions of the page as one. */
export class MapExtensions {
    /** @param {MapPort} port what the map can do */
    constructor(port) {
        this.parts = mapStarters().map((start) => start(port));
    }

    /** @returns {Record<string, string>} what the extensions keep in the address */
    get address() {
        return Object.assign({}, ...this.parts.map(({ address }) => address));
    }

    /** @returns {string | null} what the grip of the sheet says, or null when no extension names it */
    get heading() {
        return this.parts.map(({ heading }) => heading).find((heading) => heading !== null) ?? null;
    }

    /** @returns {ReadNote[]} what the extensions read */
    get notes() {
        return this.parts.flatMap(({ notes }) => notes);
    }

    /**
     * Takes over what an address says.
     *
     * @param {string} query the query string
     * @param {boolean} returning whether the member goes back or forward
     */
    arrive(query, returning) {
        const params = new URLSearchParams(query);
        this.parts.forEach((part) => part.arrive(params, returning));
    }

    /**
     * Reads something again.
     *
     * @param {string} what the `data-map-retry` value
     * @returns {boolean} false when no extension reads it
     */
    retry(what) {
        return this.parts.some((part) => part.retry(what));
    }

    /** Tells the extensions of a step of the member. */
    moved() {
        this.parts.forEach((part) => part.moved());
    }

    /** Tells the extensions that the member starts a measurement. */
    measured() {
        this.parts.forEach((part) => part.measured());
    }

    /** Renders the parts of the extensions. */
    render() {
        this.parts.forEach((part) => part.render());
    }
}
