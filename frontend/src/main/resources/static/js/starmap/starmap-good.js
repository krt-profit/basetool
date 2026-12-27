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
 * The commodity or item the map is filtered by (REQ-MAP-024): asks the backend for its places and
 * keeps the last answer until the next one arrives.
 */

import { localisedName } from '/js/kernel/krt-localised-name.js';
import { LiveRows } from '/js/starmap/starmap-live-rows.js';
import { offerPrices } from '/js/starmap/starmap-offer-price.js';
import { MapRead } from '/js/starmap/starmap-read.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { LiveRow } from '/js/starmap/starmap-live-rows.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */

/**
 * What the member looks for.
 *
 * @typedef {object} Good
 * @property {'commodity' | 'item'} type what it is
 * @property {string} id its id
 * @property {'BUY' | 'SELL'} side what the member wants to do; an item can only be bought
 * @property {string} [name] its name, missing until the answer when a link named only the id
 */

/** @typedef {ApiDto<'StarmapOffersDto'>} GoodAnswer */

/** @typedef {ApiDto<'StarmapOfferDto'>} PlaceOffer */

/**
 * A good with its places.
 *
 * @typedef {object} ShownGood
 * @property {Good} good the good
 * @property {GoodAnswer} answer its places, best price first
 * @property {LiveRow<PlaceOffer>[]} rows its places in the order the member saw them first
 */

/** The `data-map-retry` value that asks again. */
export const RETRY_GOOD = 'good';

/**
 * Whether two goods ask for the same places.
 *
 * @param {Good | null} one a good
 * @param {Good | null} other another one
 * @returns {boolean} true for the same question
 */
export function sameGood(one, other) {
    return one?.type === other?.type && one?.id === other?.id && one?.side === other?.side;
}

/**
 * Says what the member wants to do with a good.
 *
 * @param {Good} good the good
 * @returns {string} such as „Gold verkaufen"
 */
export function goodText({ side, name }) {
    return mapText(`good.${side}`, name || mapText('good.unnamed'));
}

/** Holds the wanted good and the last answer. */
export class GoodOffers {
    /**
     * @param {(good: Good) => Promise<GoodAnswer | null>} ask asks for the places of a good, null
     *     for an unknown one
     * @param {() => void} onState hears of every change
     */
    constructor(ask, onState) {
        this.ask = ask;
        this.onState = onState;
        /** @type {Good | null} */
        this.wanted = null;
        /** @type {MapRead<GoodAnswer | null> | null} */
        this.reading = null;
        /** @type {ShownGood | null} */
        this.shown = null;
    }

    /**
     * Asks for a good, or for none.
     *
     * @param {Good | null} good the good
     */
    want(good) {
        if (sameGood(good, this.wanted)) return;
        this.reading?.rest();
        this.wanted = good;
        if (good === null) {
            this.reading = null;
            this.shown = null;
            return;
        }
        const live = new LiveRows(() => {
            if (this.reading === reading) follow();
        });
        const follow = () => {
            const { answer } = reading;
            if (answer) {
                good.name = localisedName(answer.name, answer.nameDe);
                const rows = live.arrange(
                    answer.offers ?? [],
                    ({ placeId }) => placeId ?? '',
                    offerPrices,
                );
                this.shown = { good, answer, rows };
            }
            this.onState();
        };
        const reading = new MapRead(
            () => this.ask(good),
            () => {
                if (this.reading === reading) follow();
            },
        );
        this.reading = reading;
        reading.load();
    }

    /** @returns {ShownGood | null} the last answer when it is one for the wanted good, else null */
    get current() {
        return sameGood(this.wanted, this.shown?.good ?? null) ? this.shown : null;
    }

    /** @returns {boolean} whether the wanted good does not exist */
    get unknown() {
        return this.reading?.state === 'ready' && this.reading.answer === null;
    }

    /** Asks for the wanted good again. */
    again() {
        this.reading?.again();
    }

    /** @returns {Set<string> | null} the places of the last answer, or null without one */
    get places() {
        if (this.shown === null) return null;
        return new Set((this.shown.answer.offers ?? []).flatMap(({ placeId }) => placeId ?? []));
    }

    /** @returns {ReadNote[]} what the map says about the running question */
    get notes() {
        const state = this.reading?.news ?? null;
        if (state === null || this.wanted === null) return [];
        const name = mapText('good.search', this.wanted.name || mapText('good.unnamed'));
        return [{ name, retry: RETRY_GOOD, state }];
    }
}
