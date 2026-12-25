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

/** What a route page says about its route beside the result (REQ-TRADE-108). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { groupedCode } from '/js/kernel/krt-share-code.js';
import { age, time } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/**
 * Names who added a unit route.
 *
 * @param {Pick<ApiDto<'UnitRouteSummary'>, 'contributorName' | 'own'>} route the unit route
 * @returns {string} the member, marked when it is the reader, or that they left
 */
export function contributorText({ contributorName, own }) {
    if (!contributorName) return routeText('facts.former');
    return own ? routeText('facts.you', contributorName) : contributorName;
}

/**
 * Lists the facts of a unit route.
 *
 * @param {ApiDto<'UnitRouteSummary'>} route the unit route
 * @returns {[string, string][]} the name and the value of each fact
 */
export function unitFacts(route) {
    /** @type {[string, string | null | undefined][]} */
    const facts = [
        ['facts.unit', route.unit?.name],
        ['facts.contributor', contributorText(route)],
        ['facts.note', route.note],
        ['facts.ships', String(route.ships ?? 0)],
        ['facts.snapshot', `${time(route.snapshotAt)} (${age(route.snapshotAt)})`],
    ];
    return facts.flatMap(([key, value]) => (value ? [[routeText(key), value]] : []));
}

/**
 * Lists the facts of a shared route.
 *
 * @param {{ code: string, sharedAt: string }} route the shared route
 * @returns {[string, string][]} the name and the value of each fact
 */
export function sharedFacts({ code, sharedAt }) {
    return [
        [routeText('facts.code'), groupedCode(code)],
        [routeText('facts.sharedAt'), `${time(sharedAt)} (${age(sharedAt)})`],
    ];
}

/**
 * Renders facts as the entries of a list.
 *
 * @param {[string, string][]} facts the name and the value of each fact
 * @returns {KrtHtml} the entries
 */
export function factList(facts) {
    return krtHtml`${facts.map(([name, value]) => krtHtml`<dt>${name}</dt><dd>${value}</dd>`)}`;
}
