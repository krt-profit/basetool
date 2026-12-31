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
import { latestRatings } from '/js/traderoute/latest-ratings.js';
import { aggregateText, ownReport, rated } from '/js/traderoute/rating-markup.js';
import {
    availabilityOf,
    bugsOf,
    dangerOf,
    objectKey,
    placeAddress,
} from '/js/traderoute/rating-objects.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { DetailsAddition, Offer, Terminal } from '/js/starmap/starmap-additions.js' */
/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { MapObject } from '/js/starmap/starmap-model.js' */
/** @import { RatingObject, StopRatings } from '/js/traderoute/rating-objects.js' */
/** @import { RatingsOfToday } from '/js/traderoute/ratings-of-today.js' */
/** @import { RatingAsk } from '/js/traderoute/rating-report.js' */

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
     * @param {RatingsOfToday} today the ratings of today
     */
    constructor(map, today) {
        this.today = today;
        this.place = /** @type {MapObject | null} */ (null);
        this.terminals = /** @type {Terminal[]} */ ([]);
        map.addDetails(this);
    }

    /**
     * What can be rated.
     *
     * @returns {StopRatings | null} null before the page holds ratings and for a refused member
     */
    get ratable() {
        return latestRatings.isRead ? this.today.current : null;
    }

    /**
     * Follows the member to a place.
     *
     * @param {MapObject | null} place the place, or null for none
     */
    onPlace(place) {
        this.place = place;
        this.terminals = [];
        this.follow(true);
    }

    /**
     * Follows what the place trades.
     *
     * @param {Terminal[]} terminals its terminals
     */
    onTrade(terminals) {
        this.terminals = terminals;
        this.follow();
    }

    /**
     * Shows the ratings of the place on screen, none for a place without a terminal.
     *
     * @param {boolean} [opening] whether the member just opened the place
     */
    follow(opening = false) {
        if (this.place?.tradeCount) {
            const ids = this.terminals.map(({ id = '' }) => id);
            this.today.show(this, ids, opening);
        } else this.today.hide(this);
    }

    /**
     * Renders the danger of a place.
     *
     * @param {MapObject} place the place
     * @returns {KrtHtml | null} the danger with the way to all ratings, or null for an object nobody can
     *     rate
     */
    head({ id, name }) {
        if (!this.ratable?.isPlace(id)) return null;
        const danger = dangerOf(id);
        return krtHtml`<div class="place-rating" data-testid="place-danger"><p>${rated(
            'danger',
            latestRatings.ratingOf(danger),
        )} <a class="btn btn-ghost btn-xs" href="${placeAddress({ placeId: id })}" aria-label="${routeText(
            'rate.all',
        )}: ${name}">${routeText('rate.all')}</a></p>${ownReport(latestRatings.ownOf(danger))}</div>`;
    }

    /**
     * Renders the bugs of a terminal.
     *
     * @param {Terminal} terminal the terminal
     * @returns {KrtHtml | null} the bugs with the button that reports, or null before they are read and
     *     for a terminal the route tool does not know
     */
    terminal({ id = '', name = '' }) {
        if (!this.ratable?.isTerminal(id)) return null;
        const bugs = bugsOf(id);
        return krtHtml`<div class="place-rating" data-testid="terminal-bugs"><p>${rated(
            'bugs',
            latestRatings.ratingOf(bugs),
        )} <button type="button" class="btn btn-ghost btn-xs" data-map-report="${id}" aria-label="${routeText(
            'report.of',
            name,
        )}">${routeText('report')}</button></p>${ownReport(latestRatings.ownOf(bugs))}</div>`;
    }

    /**
     * Renders the availability of a commodity.
     *
     * @param {Terminal} terminal the terminal
     * @param {Offer} offer the commodity
     * @returns {KrtHtml | null} a line per side, or null where the terminal shows no bugs either
     */
    offer(terminal, offer) {
        if (!this.ratable?.isTerminal(terminal.id ?? '')) return null;
        return krtHtml`<div class="place-rating" data-testid="offer-availability">${sidesOf(
            terminal,
            offer,
        ).map((object) => {
            const rating = latestRatings.ratingOf(object);
            return krtHtml`<p><span>${routeText('scale.AVAILABILITY')} · ${routeText(
                `report.side.${object.side}`,
            )}: ${rating ? aggregateText(rating) : krtHtml`<span class="text-muted">${routeText('rating.none')}</span>`}</span></p>${ownReport(
                latestRatings.ownOf(object),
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
            this.today.refresh(),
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
        const goods = (this.ratable?.tradedAt(id) ?? [])
            .filter((object) => names.has(objectKey(object)))
            .sort((left, right) => nameOf(left).localeCompare(nameOf(right)));
        return [
            ...(this.ratable?.isPlace(place.id)
                ? [{ title: routeText('report.danger', place.name), objects: [dangerOf(place.id)] }]
                : []),
            { title: routeText('report.bugs'), objects: [bugsOf(id)] },
            ...(goods.length > 0
                ? [{ title: routeText('report.commodity'), objects: goods, nameOf }]
                : []),
        ];
    }
}
