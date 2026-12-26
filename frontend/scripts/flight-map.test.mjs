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

/** Tests of the small map in the flight view and its way to the starmap (REQ-TRADE-188, REQ-TRADE-195). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, later } from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';

/** Answers a move with the flight at the wanted step. */
const moving = (state) => ({
    [`POST ${FLIGHT}/flight-1/position`]: ({ toStep }) => ({
        body: later(state, { step: toStep }, toStep),
    }),
});

/** Opens the view of a flight and records what its small map draws. */
async function mapped(state, answers = {}) {
    const drawn = [];
    const model = {
        systems: new Map([['s1', { id: 's1', name: 'Stanton' }]]),
        objects: new Map(['a', 'b'].map((id) => [id, { id, systemId: 's1', drawn: true }])),
    };
    for (const each of state.route.stops) each.placeId = each.terminalId ?? each.placeId;
    const page = await openFlight(state, answers, {
        map: {
            read: async () => model,
            draw: (_drawing, { data }) => {
                drawn.push(data);
                return true;
            },
        },
    });
    return { ...page, drawn, field: () => page.view().querySelector('[data-route-map]') };
}

test('the flight view shows its small map and leads to the starmap', async () => {
    const page = await mapped(flight(['a', 'b']));
    assert.equal(page.drawn.length, 0, 'nothing is read off the screen');
    await page.scrollTo();
    assert.equal(page.drawn.length, 1);
    assert.equal(page.field().getAttribute('href'), '/starmap?flight=flight-1&object=s1');
    assert.equal(
        page.view().querySelector('.flight-map .btn').getAttribute('href'),
        '/starmap?flight=flight-1',
    );
});

test('the small map follows the steps of the flight', async () => {
    const state = flight(['a', 'b'], { step: 1 });
    const page = await mapped(state, moving(state));
    await page.scrollTo();
    await page.press('[data-flight-act="on"]');
    await page.scrollTo();
    assert.equal(page.drawn.length, 2);
    assert.notDeepEqual(
        page.drawn[0].badges.map(({ state: look }) => look),
        page.drawn[1].badges.map(({ state: look }) => look),
    );
    assert.equal(page.field().getAttribute('data-route-map'), 's1');
});

test('the timeline of the flight has no small map beside it', async () => {
    const page = await mapped(flight(['a', 'b']));
    await page.press('[data-flight-act="adjust"]');
    assert.equal(page.view().querySelector('.flight-map'), null);
    await page.press('[data-flight-act="adjusted"]');
    await page.scrollTo();
    assert.equal(page.drawn.length, 1);
});
