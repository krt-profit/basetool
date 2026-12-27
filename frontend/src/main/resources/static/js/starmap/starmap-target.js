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
 * The object an address names, until the map can open it (REQ-MAP-033). The server finds it, also by
 * the id of an object that was merged or moved; its star system opens as soon as it is known.
 */

import { MapRead } from '/js/starmap/starmap-read.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * Where an object lies.
 *
 * @typedef {object} ObjectAddress
 * @property {string} id the object
 * @property {string} systemId its star system, or itself
 */

/**
 * Hears of the search.
 *
 * @typedef {object} TargetHandlers
 * @property {() => void} onState hears of every change of the loading state
 * @property {(id: string, tab: string | null) => void} onOpen opens an object, on a tab when the
 *     address names one
 * @property {() => void} onMissing hears that the map has no such object
 */

/** The `data-map-retry` value that searches again. */
export const RETRY_TARGET = 'target';

/** Holds the wanted object. */
export class MapTarget {
    /**
     * @param {(id: string) => Promise<ObjectAddress | null>} locate finds an object, null when there
     *     is none
     * @param {TargetHandlers} handlers hears of the search
     */
    constructor(locate, handlers) {
        this.locate = locate;
        this.handlers = handlers;
        /** @type {{ reading: MapRead<ObjectAddress | null>, tab: string | null, near: boolean } | null} */
        this.wanted = null;
    }

    /** @returns {boolean} whether an object is still to be opened */
    get pending() {
        return this.wanted !== null;
    }

    /** @returns {ReadNote[]} what the map says about the search */
    get notes() {
        const state = this.wanted?.reading.news ?? null;
        return state === null ? [] : [{ name: mapText('target'), retry: RETRY_TARGET, state }];
    }

    /**
     * Searches an object.
     *
     * @param {string} id its present or a former id
     * @param {string | null} tab the tab to open, or null for none
     */
    seek(id, tab) {
        this.forget();
        const reading = new MapRead(() => this.locate(id), this.handlers.onState);
        this.wanted = { reading, tab, near: false };
        reading.load();
    }

    /** Searches again after a failure. */
    again() {
        this.wanted?.reading.load();
    }

    /** Gives the object up, because the member went elsewhere. */
    forget() {
        this.wanted?.reading.rest();
        this.wanted = null;
    }

    /**
     * Opens what the loaded systems allow: the star system first, then the object.
     *
     * @param {StarmapModel} model the loaded objects
     */
    follow(model) {
        const { wanted, handlers } = this;
        if (wanted?.reading.state !== 'ready') return;
        const found = wanted.reading.answer;
        const known = found !== null && model.pathTo(found.id).length > 0;
        if (known) {
            this.forget();
            handlers.onOpen(found.id, wanted.tab);
        } else if (found === null || model.checksums.has(found.systemId)) {
            this.forget();
            handlers.onMissing();
        } else if (!wanted.near && model.systems.has(found.systemId)) {
            wanted.near = true;
            handlers.onOpen(found.systemId, null);
        }
    }
}
