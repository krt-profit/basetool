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

/** The trade routes of an operation's missions, for reading only (REQ-TRADE-104). */

import { busyWhile } from '/js/kernel/krt-busy.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { addressPart } from '/js/traderoute/route-address.js';
import { besideExpected } from '/js/traderoute/route-cautious.js';
import { estimatedDuration, estimatedRate, money } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** The list whose refresh announces a change of a mission or of its routes. */
const MISSIONS = 'op-missions-results';

/**
 * Renders the routes of the missions as one table.
 *
 * @param {ApiDto<'OperationMissionRoutesDto'>[]} missions the missions that hold routes
 * @returns {KrtHtml} the table, each route linked to its mission's tab
 */
export function operationRoutes(missions) {
    const columns = ['mission', 'route', 'ships', 'profit', 'duration', 'rate'].map((key) =>
        routeText(`operation.column.${key}`),
    );
    const cells = (/** @type {ApiDto<'MissionRouteOverview'>} */ route) => {
        const careful = besideExpected(route.profit, route.cautiousProfit);
        return [
            route.ships,
            krtHtml`${money(route.profit)}${careful && krtHtml`<span class="cell-sub">${careful}</span>`}`,
            estimatedDuration(route.seconds),
            estimatedRate(route.profitPerHour),
        ].map((value, index) => krtHtml`<td data-label="${columns[index + 2]}">${value}</td>`);
    };
    return krtHtml`<table class="data-table data-table--stack"><thead><tr>${columns.map(
        (name) => krtHtml`<th scope="col">${name}</th>`,
    )}</tr></thead><tbody>${missions.flatMap(({ missionId, missionName, routes = [] }) =>
        routes.map(
            (route) =>
                krtHtml`<tr><td><a href="/missions/${addressPart(missionId)}?tab=routes"><span class="cell-title">${missionName}</span></a></td><td data-label="${columns[1]}"><strong>${route.name}</strong> <span class="text-muted">${route.title}</span></td>${cells(route)}</tr>`,
        ),
    )}</tbody></table>`;
}

/**
 * Reads the routes and shows them; the card stays away while there are none.
 *
 * @param {HTMLElement} card the card of the routes
 */
async function refreshOperationRoutes(card) {
    const list = /** @type {HTMLElement} */ (document.getElementById('operation-routes-list'));
    const lost = /** @type {HTMLElement} */ (document.getElementById('operation-routes-lost'));
    try {
        const url = `/api/proxy/operations/${addressPart(card.dataset.operationId)}/trade-routes`;
        const missions = await busyWhile(list, () =>
            krtFetch.getJson(url, { key: 'operation-routes' }),
        );
        heldDraw(list, () => patchHtml(list, operationRoutes(missions)))();
        lost.hidden = true;
        card.hidden = missions.length === 0;
    } catch (error) {
        if (/** @type {Error} */ (error).name === 'AbortError') return;
        lost.hidden = false;
        card.hidden = false;
    }
}

const operationCard = document.getElementById('operation-routes');
if (operationCard) {
    document.addEventListener('krt:swapped', (event) => {
        const { container } = /** @type {CustomEvent<{ container?: HTMLElement }>} */ (event)
            .detail;
        if (container?.id === MISSIONS) void refreshOperationRoutes(operationCard);
    });
    void refreshOperationRoutes(operationCard);
}
