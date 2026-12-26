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

/** How long the buttons that move the convoy rest after a step, in milliseconds. */
export const REST = 500;

/** How long a write may stay open after it was sent, in milliseconds. */
const OPEN_FOR = 60_000;

/**
 * Stops the clock for a test.
 *
 * @param {import('node:test').TestContext} context the test, which starts it again
 * @returns {(page: any) => Promise<void>} lets the time of an open write pass on a page
 */
export function stopClock({ mock }) {
    let now = 0;
    mock.method(Date, 'now', () => now);
    return async (page) => {
        now += OPEN_FOR;
        await page.elapse(OPEN_FOR);
    };
}

/** Runs the timers of a page that wait for some milliseconds. */
export async function elapse({ did }, wanted) {
    did.timers.forEach((timer, index) => {
        if (timer?.delay !== wanted) return;
        delete did.timers[index];
        timer.run();
    });
    await settle();
}

/**
 * Holds the pointer down on an element.
 *
 * @returns {{ release: () => Promise<void> }} lifts it, which clicks the element
 */
function hold({ did }, element) {
    const hear = (type) => {
        for (const run of did.heard[type] ?? []) {
            run({ type, isPrimary: true, button: 0, target: element });
        }
    };
    hear('pointerdown');
    return {
        release: async (click = () => element.click()) => {
            hear('pointerup');
            click();
            hear('click');
            await elapse({ did }, 0);
        },
    };
}

/**
 * Opens the planner on a running flight.
 *
 * @param {object | null} state the flight, or null when the member flies nothing
 * @param {Record<string, (payload: any) => object>} [answers] what the backend answers beside it
 * @param {object} [page] what else the page opens with, and `rested: false` for one whose buttons still
 *     rest
 * @returns {Promise<any>} the page with the flight the backend holds in `held.state`
 */
export async function openFlight(state, answers = {}, { rested = true, ...page } = {}) {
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
    if (rested) await elapse(opened, REST);
    const view = () => opened.document.getElementById('flight-layer-content');
    return {
        ...opened,
        held,
        settle,
        view,
        elapse: (wanted) => elapse(opened, wanted),
        hold: (selector) => hold(opened, view().querySelector(selector)),
        press: async (selector) => {
            await elapse(opened, REST);
            await opened.press(selector);
        },
        notice: () => view().querySelector('[data-flight-notice] span')?.textContent ?? '',
        text: () => view().textContent.replace(/\s+/g, ' '),
        signal: async () => {
            opened.did.topics[TOPIC].onChanged(['flight']);
            await settle();
        },
    };
}
