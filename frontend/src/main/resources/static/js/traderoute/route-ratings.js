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
import { availabilityOf, bugsOf, dangerOf, placeAddress } from '/js/traderoute/rating-objects.js';
import { asksOfStop } from '/js/traderoute/rating-report.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { StopRatings } from '/js/traderoute/rating-objects.js' */
/** @import { RatingAsk } from '/js/traderoute/rating-report.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @typedef {ApiDto<'TradeRouteStop'>} Stop */

/**
 * What the ratings of a route work with.
 *
 * @typedef {object} RouteRatingPorts
 * @property {(terminalIds: string[]) => Promise<StopRatings>} read reads the member's own reports
 * @property {(title: string, asks: RatingAsk[], onSent: () => void) => void} report asks what the
 *     member observed
 * @property {boolean} [placePages] whether a stop leads to all ratings of its place, which it does
 *     when left out
 */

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
        this.own = /** @type {StopRatings | null} */ (null);
        root.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { routeRate } = button?.dataset ?? {};
            if (routeRate !== undefined) this.rate(this.stops[Number(routeRate)]);
        });
    }

    /**
     * Follows the drawn route and reads the member's reports once per set of stops.
     *
     * @param {Stop[]} stops its stops
     */
    follow(stops) {
        this.stops = stops;
        const asked = [...new Set(stops.map(({ terminalId = '' }) => terminalId))].sort().join();
        if (asked === this.asked) return;
        this.asked = asked;
        this.own = null;
        this.refresh();
    }

    /** Reads the member's own reports anew. Without an answer the route shows none. */
    async refresh() {
        const { asked } = this;
        if (asked === '') return;
        try {
            const own = await this.ports.read(asked.split(','));
            if (asked !== this.asked) return;
            this.own = own;
        } catch (_ignored) {
            return;
        }
        this.redraw();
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
        ].map(({ name, object }) => ownReport(object && (this.own?.ownOf(object) ?? null), name));
        return krtHtml`<p class="route-ratings">${
            terminal && !place
                ? krtHtml`<span class="text-muted">${routeText('rating.danger')}: ${routeText('rating.unplaced')}</span>`
                : rated('danger', danger)
        }${rated('bugs', bugs)}</p>${own}<div class="route-actions"><button type="button" class="btn btn-ghost btn-xs" data-route-rate="${index}" aria-label="${routeText('rate')}: ${terminalName}">${routeText(
            'rate',
        )}</button>${
            terminal && placePages
                ? krtHtml`<a class="btn btn-ghost btn-xs" href="${placeAddress(terminal)}" aria-label="${routeText('rate.all')}: ${terminalName}">${routeText('rate.all')}</a>`
                : ''
        }</div>`;
    }
}
