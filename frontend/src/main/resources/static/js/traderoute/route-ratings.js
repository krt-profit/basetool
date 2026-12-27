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
import { beginAsk, latestRatings } from '/js/traderoute/latest-ratings.js';
import { lossOf } from '/js/traderoute/lost-answer.js';
import { ownReport, rated } from '/js/traderoute/rating-markup.js';
import {
    availabilityOf,
    bugsOf,
    dangerAtKey,
    dangerOf,
    isAbove,
    objectKey,
    placeAddress,
} from '/js/traderoute/rating-objects.js';
import { asksOfStop } from '/js/traderoute/rating-report.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { LostRatings, Rating } from '/js/traderoute/latest-ratings.js' */
/** @import { RatingObject, StopRatings } from '/js/traderoute/rating-objects.js' */
/** @import { RatingAsk } from '/js/traderoute/rating-report.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'TradeRouteStop'>} Stop */
/** @typedef {ApiDto<'RouteOfferFilters'>} OfferFilters */
/** @typedef {NonNullable<Stop['violations']>[number]} Violation */

/** What stands for a route that keeps its ratings. */
const NONE_LOST = /** @type {LostRatings} */ (new Map());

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

/** Shows the ratings of the drawn route and lets the member rate its stops. */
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
        /** The terminals of the drawn route, whose ratings were asked for. */
        this.terminals = '';
        /** The number of the request the drawn route answered. */
        this.routeAsked = 0;
        this.lost = NONE_LOST;
        /** The number of the last read this view asked for, whatever became of it. */
        this.readAsked = 0;
        root.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { routeRate } = button?.dataset ?? {};
            if (routeRate !== undefined) this.rate(this.stops[Number(routeRate)]);
        });
    }

    /**
     * Follows the route that is about to be drawn and reads the ratings once per set of terminals and once
     * per doubt.
     *
     * @param {Stop[]} stops its stops
     * @param {number} asked the number of the request it answered, 0 for a route from before the page
     * @param {LostRatings} [lost] the ratings it lost since
     * @param {number} [doubted] the number of the request since which a lost one may count again
     */
    follow(stops, asked, lost = NONE_LOST, doubted = 0) {
        this.stops = stops;
        this.routeAsked = asked;
        this.lost = lost;
        const ids = stops.map(({ terminalId = '' }) => terminalId);
        const terminals = [...new Set(ids)].sort().join();
        if (terminals === this.terminals && doubted <= this.readAsked) return;
        this.terminals = terminals;
        this.refresh();
    }

    /**
     * Reads the ratings anew and draws what the page knows then, which another view may have read. A refusal
     * takes them away, any other failure leaves them.
     */
    async refresh() {
        if (this.terminals === '') return;
        const ids = this.terminals.split(',');
        const asked = beginAsk();
        this.readAsked = asked;
        try {
            latestRatings.take(await this.ports.read(ids), asked, ids);
        } catch (error) {
            if (lossOf(error) !== null) latestRatings.refuse(asked);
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
        const newest = (
            /** @type {Rating} */ came,
            /** @type {RatingObject | null} */ object,
            key = objectKey(object ?? {}),
        ) => latestRatings.pick(came, this.lost.get(key) ?? this.routeAsked, object);
        const place = placeId ? dangerOf(placeId) : null;
        const danger = newest(stop.danger, place, dangerAtKey(terminalId));
        const bugs = newest(stop.bugs, bugsOf(terminalId));
        return /** @type {Stop} */ ({
            ...stop,
            danger,
            bugs,
            violations: violationsOf(stop, { danger, bugs }, limits),
            trades: trades?.map((trade) => {
                const { commodityId = '', side = 'PURCHASE' } = trade;
                const sold = availabilityOf(terminalId, commodityId, side);
                return { ...trade, availability: newest(trade.availability, sold) };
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
        ].map(({ name, object }) => ownReport(object && latestRatings.ownOf(object), name));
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
