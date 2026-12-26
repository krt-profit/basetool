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

/** Opens the planner page on a running flight for the node tests of the flight surfaces. */

import { openPage, READS, settle } from './route-page.mjs';

/** The address of the member's flight. */
export const FLIGHT = '/api/proxy/trade-routes/flight';

/** The member's live-sync room. */
const TOPIC = 'traderoutes:member';

/**
 * Opens the planner on a running flight.
 *
 * @param {object | null} state the flight, or null when the member flies nothing
 * @param {Record<string, (payload: any) => object>} [answers] what the backend answers beside it
 * @param {object} [page] what else the page opens with
 * @returns {Promise<any>} the page with the flight the backend holds in `held.state`
 */
export async function openFlight(state, answers = {}, page = {}) {
    const held = { state };
    const opened = await openPage({
        templates: [
            'planner',
            'fragments/route-form',
            'fragments/route-dialogs',
            'fragments/flight-layer',
            'fragments/flight-bar',
        ],
        entry: ['flight-bar', 'trade-routes-planner'],
        root: 'route-planner',
        data: { liveSyncTopic: TOPIC },
        topic: TOPIC,
        hash: '#flight',
        answers: {
            ...READS,
            [`GET ${FLIGHT}`]: () => (held.state ? { body: held.state } : { status: 204 }),
            ...answers,
        },
        ...page,
    });
    const view = () => opened.document.getElementById('flight-layer-content');
    return {
        ...opened,
        held,
        settle,
        view,
        text: () => view().textContent.replace(/\s+/g, ' '),
        signal: async () => {
            opened.did.topics[TOPIC].onChanged(['flight']);
            await settle();
        },
    };
}
