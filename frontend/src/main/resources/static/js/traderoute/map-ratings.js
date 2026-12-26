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
 * The ratings in the place details of the starmap (REQ-TRADE-196): the danger in the head, the bugs and
 * the availability in *Handel*. A member the route tool refuses sees none.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { aggregateText, ownReport, rated } from '/js/traderoute/rating-markup.js';
import {
    availabilityOf,
    bugsOf,
    dangerOf,
    objectKey,
    placeAddress,
} from '/js/traderoute/rating-objects.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { DATA_TOPIC } from '/js/traderoute/route-live.js';
import { readRatings } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { DetailsAddition, Offer, Terminal } from '/js/starmap/starmap-additions.js' */
/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { MapObject } from '/js/starmap/starmap-model.js' */
/** @import { RatingObject, StopRatings } from '/js/traderoute/rating-objects.js' */
/** @import { RatingAsk } from '/js/traderoute/rating-report.js' */

/** The answers to a member who may not use the route tool and while its switch is off. */
const REFUSED = [403, 404];

/**
 * Whether an object can be rated as a place. A star, planet or moon stands in for the unlinked place
 * of a terminal and is none itself (REQ-TRADE-116).
 *
 * @param {MapObject} object the object
 * @returns {boolean} true for a place
 */
const isRatedPlace = ({ kind }) => kind !== 'CELESTIAL_BODY';

/**
 * Names the sides a terminal trades a commodity on.
 *
 * @param {Terminal} terminal the terminal
 * @param {Offer} offer the commodity
 * @returns {RatingObject[]} its availabilities
 */
function sidesOf({ id = '' }, { materialId = '', buyPrice, sellPrice }) {
    return [
        ...(buyPrice == null ? [] : [availabilityOf(id, materialId, 'PURCHASE')]),
        ...(sellPrice == null ? [] : [availabilityOf(id, materialId, 'SALE')]),
    ];
}

/**
 * Shows the ratings of the place on screen and lets the member report on it.
 *
 * @implements {DetailsAddition}
 */
export class MapRatings {
    /**
     * @param {MapPort} map what the map can do
     * @param {string | undefined} ownTopic the member's own room
     */
    constructor(map, ownTopic) {
        this.map = map;
        this.place = /** @type {MapObject | null} */ (null);
        this.terminals = /** @type {Terminal[]} */ ([]);
        this.ratings = /** @type {StopRatings | null} */ (null);
        /** The terminals whose availability `ratings` holds. */
        this.covered = /** @type {Set<string>} */ (new Set());
        this.refused = false;
        /** Counts the reads, so that an older answer cannot replace a newer one. */
        this.turn = 0;
        map.addDetails(this);
        if (ownTopic) map.join(ownTopic, { reports: () => void this.read() });
        map.join(DATA_TOPIC, {
            data: () => {
                this.refused = false;
                void this.read();
            },
        });
    }

    /**
     * Follows the member to a place.
     *
     * @param {MapObject | null} place the place, or null for none
     */
    onPlace(place) {
        this.place = place;
        this.terminals = [];
        if (this.ratings === null) void this.read();
    }

    /**
     * Follows what the place trades.
     *
     * @param {Terminal[]} terminals its terminals
     */
    onTrade(terminals) {
        this.terminals = terminals;
        void this.read();
    }

    /** Reads the ratings the place on screen needs. After a failure those from before stay. */
    async read() {
        if (this.refused || !this.place?.tradeCount) return;
        this.turn += 1;
        const { turn } = this;
        const ids = this.terminals.map(({ id = '' }) => id);
        try {
            const ratings = await readRatings(ids);
            if (turn !== this.turn) return;
            this.ratings = ratings;
            this.covered = new Set(ids);
        } catch (error) {
            const { status } = /** @type {KrtReadError} */ (error);
            if (turn !== this.turn || !REFUSED.includes(status)) return;
            this.refused = true;
            this.ratings = null;
        }
        this.map.render();
    }

    /**
     * Renders the danger of a place.
     *
     * @param {MapObject} place the place
     * @returns {KrtHtml | null} the danger with the way to all ratings, or null for a place without a
     *     commodity terminal and for a celestial body
     */
    head(place) {
        const { ratings } = this;
        const { id, name, tradeCount } = place;
        if (ratings === null || tradeCount === 0 || !isRatedPlace(place)) return null;
        const danger = dangerOf(id);
        return krtHtml`<div class="place-rating" data-testid="place-danger"><p>${rated(
            'danger',
            ratings.of(danger),
        )} <a class="btn btn-ghost btn-xs" href="${placeAddress({ placeId: id })}" aria-label="${routeText(
            'rate.all',
        )}: ${name}">${routeText('rate.all')}</a></p>${ownReport(ratings.ownOf(danger))}</div>`;
    }

    /**
     * Renders the bugs of a terminal.
     *
     * @param {Terminal} terminal the terminal
     * @returns {KrtHtml | null} the bugs with the button that reports, or null before they are read
     */
    terminal({ id = '', name = '' }) {
        const { ratings } = this;
        if (ratings === null || !this.covered.has(id)) return null;
        const bugs = bugsOf(id);
        return krtHtml`<div class="place-rating" data-testid="terminal-bugs"><p>${rated(
            'bugs',
            ratings.of(bugs),
        )} <button type="button" class="btn btn-ghost btn-xs" data-map-report="${id}" aria-label="${routeText(
            'report.of',
            name,
        )}">${routeText('report')}</button></p>${ownReport(ratings.ownOf(bugs))}</div>`;
    }

    /**
     * Renders the availability of a commodity.
     *
     * @param {Terminal} terminal the terminal
     * @param {Offer} offer the commodity
     * @returns {KrtHtml | null} a line per side, or null before they are read
     */
    offer(terminal, offer) {
        const { ratings } = this;
        if (ratings === null || !this.covered.has(terminal.id ?? '')) return null;
        return krtHtml`<div class="place-rating" data-testid="offer-availability">${sidesOf(
            terminal,
            offer,
        ).map((object) => {
            const rating = ratings.of(object);
            return krtHtml`<p><span>${routeText('rating.availability')} · ${routeText(
                `report.side.${object.side}`,
            )}: ${rating ? aggregateText(rating) : krtHtml`<span class="text-muted">${routeText('rating.none')}</span>`}</span></p>${ownReport(
                ratings.ownOf(object),
            )}`;
        })}</div>`;
    }

    /**
     * Asks what the member observed at the terminal of a pressed button.
     *
     * @param {HTMLElement} button the button
     */
    onPress(button) {
        const terminal = this.terminals.find(({ id }) => id === button.dataset.mapReport);
        const { place } = this;
        if (!terminal || !place) return;
        openReportDialog(routeText('report.title.stop'), this.asksOf(place, terminal), () =>
            this.read(),
        );
    }

    /**
     * Asks about everything a member can observe at a terminal (REQ-TRADE-130).
     *
     * @param {MapObject} place its place
     * @param {Terminal} terminal the terminal
     * @returns {RatingAsk[]} the questions
     */
    asksOf(place, terminal) {
        const { id = '' } = terminal;
        const names = new Map(
            (terminal.offers ?? []).flatMap((offer) =>
                sidesOf(terminal, offer).map((object) => [
                    objectKey(object),
                    `${localisedName(offer.name, offer.nameDe)} · ${routeText(`report.side.${object.side}`)}`,
                ]),
            ),
        );
        const nameOf = (/** @type {RatingObject} */ object) => names.get(objectKey(object)) ?? '';
        const goods = (this.ratings?.tradedAt(id) ?? [])
            .filter((object) => names.has(objectKey(object)))
            .sort((left, right) => nameOf(left).localeCompare(nameOf(right)));
        return [
            ...(isRatedPlace(place)
                ? [{ title: routeText('report.danger', place.name), objects: [dangerOf(place.id)] }]
                : []),
            { title: routeText('report.bugs'), objects: [bugsOf(id)] },
            ...(goods.length > 0
                ? [{ title: routeText('report.commodity'), objects: goods, nameOf }]
                : []),
        ];
    }
}
