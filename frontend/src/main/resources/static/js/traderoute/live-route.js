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

/** The route of a running flight, which may change while a dialog that stores it is open (REQ-TRADE-148). */

/** @import { StorableRoute } from '/js/traderoute/route-content.js' */
/** @import { ComputedRoute, FlownRoute } from '/js/traderoute/route-work.js' */

/**
 * The route of a running flight.
 *
 * @typedef {object} LiveRoute
 * @property {() => FlownRoute} current names it as the page shows it
 * @property {() => Promise<string>} renew reads it again and says that it changed
 */

/**
 * A route a dialog stores, with what it holds as far as the page knows that.
 *
 * @typedef {Pick<StorableRoute, 'content'> & { route: ComputedRoute | LiveRoute }} StoredFrom
 */

/**
 * Names a route for a request.
 *
 * @param {ComputedRoute | LiveRoute} route the route
 * @returns {ComputedRoute | FlownRoute} the job result, or the flight as it is now
 */
export const sourceOf = (route) => ('current' in route ? route.current() : route);

/**
 * Finds what reads a route again that changed since the page read it.
 *
 * @param {ComputedRoute | LiveRoute} route the route
 * @returns {LiveRoute['renew'] | undefined} nothing for a job result, which never changes
 */
export const renewalOf = (route) => ('renew' in route ? route.renew : undefined);
