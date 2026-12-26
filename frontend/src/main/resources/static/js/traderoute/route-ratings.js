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

/** @import { RatingAggregate, StopRatings } from '/js/traderoute/rating-objects.js' */
/** @import { RatingAsk } from '/js/traderoute/rating-report.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'TradeRouteStop'>} Stop */
/** @typedef {ApiDto<'RouteOfferFilters'>} OfferFilters */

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
 * @param {RatingAggregate | null | undefined} rating the rating, undefined while nobody read it
 * @returns {KrtHtml | null} the rating or that too few members reported, null for an unknown one
 */
function known(scale, rating) {
    return rating === undefined ? null : rated(scale, rating);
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
        this.asked = '';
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
     * Follows the route that is drawn and reads the ratings once per set of stops.
     *
     * @param {Stop[]} stops its stops
     */
    follow(stops) {
        this.stops = stops;
        const asked = [...new Set(stops.map(({ terminalId = '' }) => terminalId))].sort().join();
        if (asked === this.asked) return;
        this.asked = asked;
        this.read = null;
        this.refresh();
    }

    /** Reads the ratings anew. Without an answer the route shows no own report. */
    async refresh() {
        const { asked } = this;
        this.reads += 1;
        const turn = this.reads;
        if (asked === '') return;
        try {
            const read = await this.ports.read(asked.split(','));
            if (turn !== this.reads) return;
            this.read = read;
        } catch (_ignored) {
            return;
        }
        this.redraw();
    }

    /**
     * Completes a route the tab kept without its combined ratings by those of today. A stop violates a
     * rating limit only beside the rating that says so.
     *
     * @param {Route} route the route
     * @param {OfferFilters} [limits] the limits of the request the route answers
     * @returns {Route} the route; a rating nobody knows yet stays undefined
     */
    complete(route, limits = {}) {
        return { ...route, stops: route.stops?.map((stop) => this.completeStop(stop, limits)) };
    }

    /**
     * Completes a stop.
     *
     * @param {Stop} stop the stop
     * @param {OfferFilters} limits the limits of the request
     * @returns {Stop} the stop with the ratings that are known, null where too few members reported as
     *     the backend sends it
     */
    completeStop(stop, { maxDanger, maxBugs }) {
        const { terminalId = '', trades, violations } = stop;
        const placeId = this.choices.terminal(terminalId)?.placeId;
        const {
            danger = placeId ? this.read?.of(dangerOf(placeId)) : undefined,
            bugs = this.read?.of(bugsOf(terminalId)),
        } = stop;
        const unproven = [
            !stop.danger && !isAbove(danger, maxDanger) && 'DANGER',
            !stop.bugs && !isAbove(bugs, maxBugs) && 'BUGS',
        ];
        return /** @type {Stop} */ ({
            ...stop,
            danger,
            bugs,
            violations: violations?.filter((violation) => !unproven.includes(violation)),
            trades: trades?.map((trade) => {
                const { commodityId = '', side = 'PURCHASE' } = trade;
                const sold = availabilityOf(terminalId, commodityId, side);
                const { availability = this.read?.of(sold) } = trade;
                return { ...trade, availability };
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
     * @param {Stop} stop the stop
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
