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

/** The ratings at the stops of a route, with the member's own reports beside them (REQ-TRADE-131). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { ownReport, rated } from '/js/traderoute/rating-markup.js';
import {
    availabilityOf,
    bugsOf,
    dangerOf,
    isAbove,
    placeAddress,
} from '/js/traderoute/rating-objects.js';
import { asksOfStop } from '/js/traderoute/rating-report.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RatingAggregate, RatingObject, StopRatings } from '/js/traderoute/rating-objects.js' */
/** @import { RatingAsk } from '/js/traderoute/rating-report.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'TradeRouteStop'>} Stop */
/** @typedef {ApiDto<'RouteOfferFilters'>} OfferFilters */
/** @typedef {RatingAggregate | null | undefined} Rating none when too few members reported, undefined while unread */
/** @typedef {NonNullable<Stop['violations']>[number]} Violation */

/**
 * What the ratings of a route work with.
 *
 * @typedef {object} RouteRatingPorts
 * @property {(terminalIds: string[]) => Promise<StopRatings>} read reads the combined ratings of today and
 *     the member's own reports
 * @property {(title: string, asks: RatingAsk[], onSent: () => void) => void} report asks what the
 *     member observed
 * @property {boolean} [placePages] whether a stop leads to all ratings of its place, which it does
 *     when left out
 */

/**
 * Renders a combined rating once it is known.
 *
 * @param {'danger' | 'bugs'} scale what is rated
 * @param {Rating} rating the rating
 * @returns {KrtHtml | null} the rating or that too few members reported, null for an unknown one
 */
function known(scale, rating) {
    return rating === undefined ? null : rated(scale, rating);
}

/**
 * Names the combined ratings a route came with, so that a route with others tells itself apart.
 *
 * @param {Stop[]} stops its stops
 * @returns {string} the ratings
 */
function ratingsKey(stops) {
    return JSON.stringify(
        stops.map(({ terminalId, danger, bugs, trades }) => ({
            terminalId,
            danger,
            bugs,
            trades: trades?.map(({ commodityId, side, availability }) => ({
                commodityId,
                side,
                availability,
            })),
        })),
    );
}

/**
 * Judges a stop by the ratings beside it. Without the limits of the request it goes on breaking what it
 * broke while the rating is no better.
 *
 * @param {Stop} stop the stop as it came
 * @param {{ danger: Rating, bugs: Rating }} shown the ratings that show
 * @param {OfferFilters} [limits] the limits of the request, left out where nobody knows them
 * @returns {Violation[]} what it breaks
 */
function violationsOf({ danger, bugs, violations = [] }, shown, limits) {
    const isBroken = (
        /** @type {Violation} */ name,
        /** @type {Rating} */ came,
        /** @type {Rating} */ rating,
        /** @type {number | null | undefined} */ most,
    ) => {
        if (limits) return isAbove(rating, most);
        return violations.includes(name) && (rating?.value ?? 0) >= (came?.value ?? Infinity);
    };
    const judged = /** @type {Map<Violation, boolean>} */ (
        new Map([
            ['DANGER', isBroken('DANGER', danger, shown.danger, limits?.maxDanger)],
            ['BUGS', isBroken('BUGS', bugs, shown.bugs, limits?.maxBugs)],
        ])
    );
    const kept = violations.filter((violation) => judged.get(violation) !== false);
    const added = [...judged.keys()].filter((name) => judged.get(name) && !kept.includes(name));
    return [...kept, ...added];
}

/**
 * Shows the ratings of the drawn route and lets the member rate its stops. Of the route and the read of its
 * ratings the one that answered last counts.
 */
export class RouteRatings {
    /**
     * @param {HTMLElement} root the element the route is drawn into
     * @param {RouteChoices} choices knows the places of the terminals
     * @param {RouteRatingPorts} ports what the ratings work with
     * @param {() => void} redraw draws the route anew
     */
    constructor(root, choices, ports, redraw) {
        this.choices = choices;
        this.ports = ports;
        this.redraw = redraw;
        this.stops = /** @type {Stop[]} */ ([]);
        this.asked = '';
        /** The ratings the drawn route came with. */
        this.came = '';
        /** Whether the drawn route came after the last read, which then holds only what the route leaves open. */
        this.isBehind = true;
        /** How often the ratings were asked for; only the last answer counts. */
        this.reads = 0;
        this.read = /** @type {StopRatings | null} */ (null);
        root.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { routeRate } = button?.dataset ?? {};
            if (routeRate !== undefined) this.rate(this.stops[Number(routeRate)]);
        });
    }

    /**
     * Follows the route that is about to be drawn and reads the ratings once it has other terminals or
     * came with other ratings than the one before.
     *
     * @param {Stop[]} stops its stops as the backend sent them
     */
    follow(stops) {
        this.stops = stops;
        const asked = [...new Set(stops.map(({ terminalId = '' }) => terminalId))].sort().join();
        const came = ratingsKey(stops);
        if (asked === this.asked && came === this.came) return;
        if (asked !== this.asked) this.read = null;
        this.asked = asked;
        this.came = came;
        this.isBehind = true;
        this.refresh();
    }

    /** Reads the ratings anew. Without an answer the route shows what is known already. */
    async refresh() {
        const { asked } = this;
        this.reads += 1;
        const turn = this.reads;
        if (asked === '') return;
        try {
            const read = await this.ports.read(asked.split(','));
            if (turn !== this.reads) return;
            this.read = read;
            this.isBehind = false;
        } catch (_ignored) {
            return;
        }
        this.redraw();
    }

    /**
     * Gives the followed route the ratings that count. A stop violates a rating limit only beside the
     * rating that says so.
     *
     * @param {Route} route the route as the backend sent it, or as the tab kept it without its ratings
     * @param {OfferFilters} [limits] the limits of the request the route answers, left out where nobody
     *     knows them
     * @returns {Route} the route; a rating nobody knows yet stays undefined
     */
    complete(route, limits) {
        return { ...route, stops: route.stops?.map((stop) => this.completeStop(stop, limits)) };
    }

    /**
     * Picks the rating that counts.
     *
     * @param {Rating} came the one the route came with
     * @param {RatingObject | null} object what is rated, null for a place nobody knows
     * @returns {Rating} the rating
     */
    newest(came, object) {
        const isRead = this.read !== null && object !== null;
        return isRead && (came === undefined || !this.isBehind) ? this.read?.of(object) : came;
    }

    /**
     * Completes a stop.
     *
     * @param {Stop} stop the stop
     * @param {OfferFilters} [limits] the limits of the request
     * @returns {Stop} the stop with the ratings that are known, null where too few members reported as
     *     the backend sends it
     */
    completeStop(stop, limits) {
        const { terminalId = '', trades } = stop;
        const placeId = this.choices.terminal(terminalId)?.placeId;
        const danger = this.newest(stop.danger, placeId ? dangerOf(placeId) : null);
        const bugs = this.newest(stop.bugs, bugsOf(terminalId));
        return /** @type {Stop} */ ({
            ...stop,
            danger,
            bugs,
            violations: violationsOf(stop, { danger, bugs }, limits),
            trades: trades?.map((trade) => {
                const { commodityId = '', side = 'PURCHASE' } = trade;
                const sold = availabilityOf(terminalId, commodityId, side);
                return { ...trade, availability: this.newest(trade.availability, sold) };
            }),
        });
    }

    /**
     * Asks what the member observed at a stop.
     *
     * @param {Stop} stop the stop
     */
    rate(stop) {
        this.ports.report(
            routeText('report.title.stop'),
            asksOfStop(stop, this.choices.terminal(stop.terminalId)),
            () => this.refresh(),
        );
    }

    /**
     * Renders the ratings of a stop.
     *
     * @param {Stop} stop the completed stop
     * @param {number} index its position
     * @returns {KrtHtml} danger and bugs, the member's own reports, the button that rates the stop and
     *     the way to all ratings
     */
    at({ terminalId = '', terminalName = '', danger, bugs, trades = [] }, index) {
        const terminal = this.choices.terminal(terminalId);
        const place = terminal?.placeId;
        const { placePages = true } = this.ports;
        const own = [
            { name: routeText('rating.danger'), object: place ? dangerOf(place) : null },
            { name: routeText('rating.bugs'), object: bugsOf(terminalId) },
            ...trades.map(({ commodityId = '', commodityName = '', side = 'PURCHASE' }) => ({
                name: commodityName,
                object: availabilityOf(terminalId, commodityId, side),
            })),
        ].map(({ name, object }) => ownReport(object && (this.read?.ownOf(object) ?? null), name));
        return krtHtml`<p class="route-ratings">${
            terminal && !place
                ? krtHtml`<span class="text-muted">${routeText('rating.danger')}: ${routeText('rating.unplaced')}</span>`
                : known('danger', danger)
        }${known('bugs', bugs)}</p>${own}<div class="route-actions"><button type="button" class="btn btn-ghost btn-xs" data-route-rate="${index}" aria-label="${routeText('rate')}: ${terminalName}">${routeText(
            'rate',
        )}</button>${
            terminal && placePages
                ? krtHtml`<a class="btn btn-ghost btn-xs" href="${placeAddress(terminal)}" aria-label="${routeText('rate.all')}: ${terminalName}">${routeText('rate.all')}</a>`
                : ''
        }</div>`;
    }
}
