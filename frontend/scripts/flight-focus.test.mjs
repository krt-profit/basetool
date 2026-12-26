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

/** Tests that a redraw of the flight leaves the focus and what a member types, and that one edit waits for another. */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, later, load as loading } from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { job, route, stop, trade } from './route-harness.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
const REPLAN = `POST ${JOBS}/replan`;
const UNDO = `POST ${FLIGHT}/flight-1/undo`;
const CHANGE = { keptPlan: false, before: { profit: 1000 }, lines: [] };

/** A route over some terminals. */
const over = (...ids) =>
    route(
        ids.map((id) => stop(id, id === ids.at(-1) ? [trade('SALE')] : [])),
        {},
    );

/** Finds what has the focus, by its id or the action of its button. */
const focusOf = ({ document: { activeElement } }) =>
    activeElement && (activeElement.id || activeElement.dataset.routeEdit);

/** Presses a button of the view the way a member does, with the focus on it. */
async function pressFocused(page, selector) {
    page.view().querySelector(selector).focus();
    await page.press(selector);
}

test('moving a stop leaves the focus on its button at its new place', async () => {
    const state = flight(['a', 'b', 'c', 'd', 'e']);
    const page = await openFlight(state, {
        [REPLAN]: () => {
            page.held.state = later(state, {
                route: over('a', 'b', 'd', 'c', 'e'),
                routeCounter: 1,
            });
            return {
                status: 202,
                body: job([], { result: { routes: [page.held.state.route] } }),
                after: ended.promise,
            };
        },
    });
    const ended = Promise.withResolvers();
    await page.press('[data-flight-act="adjust"]');
    await pressFocused(page, '[data-route-edit="down"][data-stop="2"]');
    assert.equal(focusOf(page), 'flight-adjust', 'while the edit runs its button is locked');

    ended.resolve();
    await page.settle();
    const { activeElement } = page.document;
    assert.equal(activeElement.dataset.routeEdit, 'down');
    assert.equal(activeElement.dataset.stop, '3');
});

test('a button that is gone after its edit leaves the focus at the heading', async () => {
    const state = flight(['a', 'b', 'c', 'd']);
    const page = await openFlight(state, {
        [REPLAN]: () => {
            page.held.state = later(state, { route: over('a', 'b', 'd'), routeCounter: 1 });
            return { status: 202, body: job([], { result: { routes: [page.held.state.route] } }) };
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await pressFocused(page, '[data-route-edit="remove"][data-stop="2"]');
    assert.notEqual(focusOf(page), null);
    assert.ok(page.view().contains(page.document.activeElement));
});

test('what another device adds above a form leaves its focus and what is typed', async () => {
    const state = flight(['a', 'b'], {
        loadingJobs: [loading('buy', 0, 'PURCHASE'), loading('sell', 1, 'SALE')],
    });
    const page = await openFlight(state);
    await page.press('[data-flight-act="values"]');
    const field = page.view().querySelector('[data-flight-value="scu"]');
    field.focus();
    field.value = '12';
    field.fire('input');

    const added = loading('first', 0, 'PURCHASE', { commodityId: 'spice', commodityName: 'Spice' });
    page.held.state = later(state, {
        pricesChanged: true,
        loadingJobs: [added, ...state.loadingJobs],
        routeCounter: 1,
    });
    await page.signal();
    assert.match(page.text(), /Spice/);
    assert.ok(page.document.activeElement === field);
    assert.ok(page.view().contains(field));
    assert.equal(field.value, '12');
});

test('the foot keeps the focus while a step is under way and afterwards', async () => {
    const state = flight(['a', 'b', 'c']);
    const page = await openFlight(state, {
        [`POST ${FLIGHT}/flight-1/position`]: () => ({ body: later(state, { step: 1 }) }),
    });
    const button = page.view().querySelector('[data-flight-act="on"]');
    button.focus();
    button.click();
    assert.ok(page.document.activeElement === button);
    assert.equal(button.getAttribute('aria-disabled'), 'true');
    assert.equal(button.disabled, false);
});

test('two quick taps on "Rückgängig" take one step back and say nothing', async () => {
    const state = flight(['a', 'b', 'c'], { undoSteps: 2, routeCounter: 4 });
    const stored = Promise.withResolvers();
    const page = await openFlight(state, {
        [UNDO]: () => ({
            body: later(state, { undoSteps: 1, redoSteps: 1, routeCounter: 5 }),
            after: stored.promise,
        }),
    });
    await page.press('[data-flight-act="adjust"]');
    const button = page.view().querySelector('[data-route-edit="undo"]');
    button.click();
    button.fire('click');
    await page.settle();
    assert.equal(button.disabled, true);
    assert.equal(page.view().querySelector('[data-route-edit="pin"]').disabled, true);

    stored.resolve();
    await page.settle();
    assert.deepEqual(
        page.asked(UNDO).map(({ payload }) => payload),
        [{ routeCounter: 4 }],
    );
    assert.deepEqual(page.did.errors, []);
    assert.equal(page.view().querySelector('[data-route-edit="undo"]').disabled, false);
});

test('undoing an edit another device made takes the step the server holds', async () => {
    const state = flight(['a', 'b', 'c']);
    const page = await openFlight(state, {
        [UNDO]: () => ({ body: later(state, { redoSteps: 1, routeCounter: 2 }, 2) }),
    });
    await page.press('[data-flight-act="adjust"]');
    assert.equal(page.view().querySelector('[data-route-edit="undo"]').disabled, true);

    page.held.state = later(state, { route: over('a', 'c'), undoSteps: 1, routeCounter: 1 });
    await page.signal();
    await page.press('[data-route-edit="undo"]');
    assert.deepEqual(page.asked(UNDO).at(-1).payload, { routeCounter: 1 });
    assert.match(page.text(), /Terminal b/);
    assert.equal(page.view().querySelector('[data-route-edit="redo"]').disabled, false);
});

test('a refused edit of a closed view does not hide the next change of another device', async () => {
    const state = flight(['a', 'b', 'c']);
    const ended = Promise.withResolvers();
    const page = await openFlight(state, {
        [REPLAN]: () => ({
            status: 202,
            body: job([], { result: { refusal: 'TRADE_ROUTE_FLIGHT_CHANGED', routes: [] } }),
            after: ended.promise,
        }),
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="pin"][data-stop="2"]');
    page.document.getElementById('flight-layer').fire('close');
    ended.resolve();
    await page.settle();
    assert.match(page.did.errors.at(-1), /flight\.conflict\.edit/);

    const told = page.did.successes.length;
    page.held.state = later(state, { route: over('a', 'c'), routeCounter: 1 });
    await page.signal();
    assert.equal(page.did.successes.length, told + 1);
});

test('a new plan of the rest is said to a screen reader', async () => {
    const state = flight(['a', 'b', 'c'], { pricesChanged: true });
    const page = await openFlight(state, {
        [REPLAN]: () => {
            page.held.state = later(state, { routeCounter: 1 });
            return {
                status: 202,
                body: job([], { result: { routes: [{ ...state.route, change: CHANGE }] } }),
            };
        },
    });
    const said = page.view().querySelector('[role="status"]');
    assert.equal(said.textContent, '');
    await page.press('[data-route-edit="check"]');
    assert.ok(page.view().querySelector('[role="status"]') === said);
    assert.match(said.textContent, /flight\.card.*step\.checked/);
});

test('an edit that ends with a reason the page has no words for shows another reason', async () => {
    const page = await openFlight(flight(['a', 'b'], { pricesChanged: true }), {
        [REPLAN]: () => ({
            status: 202,
            body: job([], { result: { refusal: 'TRADE_ROUTE_SOMETHING_NEW', routes: [] } }),
        }),
    });
    const texts = page.window.krtRouteI18n;
    page.window.krtRouteI18n = new Proxy(
        {},
        { get: (_none, key) => (String(key).endsWith('_NEW') ? undefined : texts[key]) },
    );
    await page.press('[data-route-edit="check"]');
    assert.match(page.did.errors.at(-1), /^refused\.other</);
});
