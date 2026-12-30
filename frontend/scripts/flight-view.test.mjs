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

/** Tests of the flight view on the planner page: the leg, the stop, what follows and a reader's view. */

import assert from 'node:assert/strict';
import test from 'node:test';
import {
    combined,
    flight,
    later,
    load as job,
    ratedFlight,
    ratingsRead,
} from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { CHOICES, leg } from './route-harness.mjs';
import { later as open, READ_RATINGS } from './route-page.mjs';

/** Answers a move with the flight at the wanted step. */
const moving = (state) => ({
    [`POST ${FLIGHT}/flight-1/position`]: ({ toStep, stepCounter }) => ({
        body: later(state, { step: toStep, stepCounter: stepCounter + 1 }, toStep),
    }),
});

test('the flight of the address opens over the page and names itself', async () => {
    const { did, document, text } = await openFlight(flight(['a', 'b']));
    assert.ok(did.opened.includes('flight-layer'));
    assert.match(document.getElementById('flight-layer-title').textContent, /^flight\.heading</);
    assert.match(text(), /Terminal a → Terminal b/);
    assert.match(text(), /flight\.money<1\.000 aUEC\|/);
});

test('the money line tells the cautious profit until every job is done', async () => {
    const shown = async (cautiousPlanned) => {
        const { text } = await openFlight(flight(['a', 'b'], { earned: 200, cautiousPlanned }));
        return text();
    };

    assert.match(await shown(740), /flight\.money<1\.200 aUEC\|.*cautious<940 aUEC\|/s);
    assert.doesNotMatch(await shown(1000), /cautious/);
});

test('the head names the stored route, and the kind of source where nobody knows its name', async () => {
    const heading = async (source) => {
        const { document } = await openFlight(flight(['a', 'b'], source));
        return document.getElementById('flight-layer-title').textContent;
    };
    assert.match(await heading({ sourceKind: 'UNIT', sourceName: 'Goldrunde' }), /<Goldrunde\|/);
    for (const sourceKind of ['SHARED', 'SAVED', 'UNIT', 'COMPUTED']) {
        const shown = await heading({ sourceKind, sourceName: null });
        assert.ok(shown.includes(`flight.source.${sourceKind}`), shown);
    }
});

test('without a flight the page says so and opens nothing', async () => {
    const { did } = await openFlight(null);
    assert.deepEqual(did.opened, []);
    assert.match(did.errors[0], /^flight\.none/);
});

test('a segment stands for each stop, filled up to the last one reached', async () => {
    const { view } = await openFlight(flight(['a', 'b', 'c'], { step: 3 }));
    const steps = view().querySelectorAll('.step-meter__step');
    assert.deepEqual(
        steps.map((step) => step.matches('.is-reached')),
        [true, true, false],
    );
    assert.match(
        view().querySelector('.step-meter').getAttribute('aria-label'),
        /flight\.position\.leg<3\|3>/,
    );
});

test('the leg names its target, the figures, the cargo aboard and the gateways as steps', async () => {
    const way = leg({
        sections: [
            { kind: 'TUNNEL', tunnel: { fromSystemName: 'Stanton', toSystemName: 'Pyro' } },
            { kind: 'TUNNEL', tunnel: { fromSystemName: 'Pyro', toSystemName: 'Nyx' } },
        ],
        detour: {
            closed: [
                { tunnel: { fromSystemName: 'Stanton', toSystemName: 'Nyx' }, reason: 'AVOIDED' },
            ],
            extraSeconds: 120,
        },
    });
    const state = flight(['a', 'b'], {
        step: 1,
        shipStates: [{ aboard: [{ commodityId: 'gold', scu: 8, value: 40 }] }],
    });
    state.route.legs = [way];
    const { view, text } = await openFlight(state);
    assert.match(text(), /flight\.leg\.to<Terminal b\|/);
    assert.match(text(), /5 min2 Gmflight\.aboard<8\|/);
    assert.deepEqual(
        view()
            .querySelectorAll('.flight-way li')
            .map((step) => step.textContent),
        ['flight.jump<Stanton|Pyro>', 'flight.jump<Pyro|Nyx>'],
    );
    const warning = view().querySelector('.flight-detour').textContent;
    assert.match(warning, /detour\.not<Stanton – Nyx/);
    assert.match(warning, /detour\.via<Pyro\|/);
    assert.match(warning, /flight\.detour\.game/);
});

test('the time of a leg is an estimate, with the reasons of the drives the reader may see', async () => {
    const legWith = async (drive, way = {}) => {
        const state = flight(['a', 'b'], { step: 1 });
        state.route.legs = [leg(way)];
        state.ships = [{ shipTypeId: 'hull', plannedScu: 46, values: { scu: 46, drive } }];
        const { view } = await openFlight(state);
        const figures = view().querySelector('.flight-step__figures');
        return [figures.textContent, figures.querySelector('.chip')?.getAttribute('title')];
    };
    const guessed = { estimates: ['FACTORY_DRIVE_ASSUMED'] };

    const [known, reason] = await legWith(guessed);
    assert.match(known, /^≈\u00a05 min/);
    assert.match(reason, /^estimate\.FACTORY_DRIVE_ASSUMED</);
    const [concealed, none] = await legWith(null);
    assert.match(concealed, /^≈\u00a05 min/);
    assert.equal(none, undefined);
    const [gap, noTime] = await legWith(guessed, { gap: 'NO_WAY', seconds: null });
    assert.match(gap, /^gap\.NO_WAY/);
    assert.equal(noTime, undefined);
});

test('a reason for an estimate the page has no words for stands as another reason', async () => {
    const state = flight(['a', 'b'], { step: 1 });
    state.route.legs = [leg({ estimates: ['SUBSTITUTE_VALUES'] })];
    const { view, window, held, signal } = await openFlight(state);
    const reason = () => view().querySelector('.flight-step__figures .chip').getAttribute('title');
    assert.match(reason(), /^estimate\.SUBSTITUTE_VALUES</);
    const time = view().querySelector('.flight-step__figures strong').textContent;
    assert.match(time, /^≈\u00a0\d/);
    const texts = window.krtRouteI18n;
    window.krtRouteI18n = new Proxy(
        {},
        { get: (_none, key) => (key === 'estimate.BRAND_NEW' ? undefined : texts[key]) },
    );
    held.state = later(state, {
        route: { ...state.route, legs: [leg({ estimates: ['BRAND_NEW'] })] },
    });
    await signal();
    assert.match(reason(), /^estimate\.other</);
});

test('"Angekommen", "Zurück" and "Stopp erledigt" move the convoy one step from where it shows', async () => {
    const state = flight(['a', 'b', 'c'], { step: 1, stepCounter: 1 });
    const { press, asked, view } = await openFlight(state, moving(state));
    const moves = () => asked(`POST ${FLIGHT}/flight-1/position`).map(({ payload }) => payload);
    await press('[data-flight-act="on"]');
    assert.deepEqual(moves().at(-1), { fromStep: 1, toStep: 2, stepCounter: 1 });
    assert.match(view().querySelector('#flight-step').textContent, /Terminal b/);
    assert.ok(view().querySelector('[data-flight-act="back"]') === null);
    await press('[data-flight-act="on"]');
    assert.deepEqual(moves().at(-1), { fromStep: 2, toStep: 3, stepCounter: 2 });
    await press('[data-flight-act="back"]');
    assert.deepEqual(moves().at(-1), { fromStep: 3, toStep: 2, stepCounter: 3 });
});

test('a step nobody confirmed says so and leaves the convoy where it is', async () => {
    const state = flight(['a', 'b'], { step: 1 });
    const { press, notice, view } = await openFlight(state, {
        [`POST ${FLIGHT}/flight-1/position`]: () => ({ status: 409, body: { detail: 'stale' } }),
    });
    await press('[data-flight-act="on"]');
    assert.match(notice(), /^flight\.not\.changed/);
    assert.match(view().querySelector('#flight-step').textContent, /flight\.leg\.to/);
});

test('"Danach" shows three stops of a route of ten and opens the rest in place', async () => {
    const ids = Array.from({ length: 10 }, (_none, index) => `t${index}`);
    const { view, press } = await openFlight(flight(ids));
    const names = () =>
        view()
            .querySelectorAll('.flight-next__stop strong')
            .map((name) => name.textContent);
    assert.deepEqual(names(), ['Terminal t1', 'Terminal t2', 'Terminal t3']);
    assert.match(
        view().querySelector('[data-flight-act="next"]').textContent,
        /flight\.next\.more<6\|/,
    );
    await press('[data-flight-act="next"]');
    assert.equal(names().length, 9);
    assert.match(
        view().querySelector('[data-flight-act="next"]').textContent,
        /flight\.next\.less/,
    );
    await press('[data-flight-act="next"]');
    assert.equal(names().length, 3);
});

test('the choice of a ship shows its share, sales first', async () => {
    const state = flight(['a', 'b'], {
        ships: [{ shipTypeId: 'cutlass' }, { hangarShipId: 'mine' }],
        loadingJobs: [
            job('buy-1', 0, 'PURCHASE'),
            job('buy-2', 0, 'PURCHASE', { ship: 1 }),
            job('sell-2', 0, 'SALE', { ship: 1 }),
        ],
    });
    const { view } = await openFlight(state);
    const rows = () =>
        view()
            .querySelectorAll('[data-flight-job]')
            .map((row) => row.dataset.flightJob);
    assert.deepEqual(rows(), ['sell-2', 'buy-1', 'buy-2']);
    const choice = view().querySelector('[data-flight-ship]');
    choice.value = '1';
    choice.fire('change');
    assert.deepEqual(rows(), ['sell-2', 'buy-2']);
});

test('a change of another device shows in place with a word about it, its end closes the layer', async () => {
    const state = flight(['a', 'b']);
    const { held, signal, did, view } = await openFlight(state);
    held.state = later(state, { step: 1 });
    await signal();
    assert.match(view().querySelector('#flight-step').textContent, /flight\.leg\.to/);
    assert.match(did.successes.at(-1), /^flight\.foreign/);
    held.state = null;
    await signal();
    assert.match(did.successes.at(-1), /^flight\.over/);
    assert.equal(did.closed.length, 1);
});

/** Opens a flight whose first stop is rated in the flight and in the read of the ratings. */
async function openRated(state, planned, today = planned, answers = {}) {
    const [first, ...others] = CHOICES.terminals;
    const terminals = [{ ...first, placeId: 'place-a', placeName: 'Place a' }, ...others];
    const all = { today };
    const page = await openFlight(ratedFlight(state, planned), {
        'GET /api/proxy/trade-routes/choices': () => ({ body: { ...CHOICES, terminals } }),
        [READ_RATINGS]: () => ratingsRead(state, all.today),
        ['GET /api/proxy/trade-routes/ratings?terminalId=a&terminalId=b&terminalId=c']: () =>
            ratingsRead(state, all.today),
        ...answers,
    });
    const said = () => page.view().querySelector('#flight-stop .route-ratings').textContent;
    const own = page.did.topics['traderoutes:member'];
    return { ...page, all, said, own };
}

test('a combined rating shows while enough members stand for it and goes in the open flight', async () => {
    const state = flight(['a', 'b']);
    const { held, signal, did, said, all } = await openRated(state, combined(4.25));
    assert.match(said(), /rating\.danger.*4,3.*rating\.bugs.*4,3/s);
    assert.doesNotMatch(said(), /rating\.none/);
    all.today = null;
    held.state = ratedFlight(state, null);
    await signal();
    assert.match(said(), /rating\.danger.*rating\.none.*rating\.bugs.*rating\.none/s);
    assert.doesNotMatch(said(), /4,3|rating\.members/);
    assert.deepEqual(did.successes, []);
});

test('an open flight reads the ratings again after a report elsewhere and after a gap', async () => {
    const { own, all, said, asked, settle } = await openRated(flight(['a', 'b']), combined(4.25));
    all.today = null;
    own.onChanged(['reports']);
    await settle();
    assert.doesNotMatch(said(), /4,3/);
    assert.match(said(), /rating\.danger.*rating\.none.*rating\.bugs.*rating\.none/s);
    const before = asked(READ_RATINGS).length;
    own.onResync();
    await settle();
    assert.ok(asked(READ_RATINGS).length > before);
});

test('a new version of the data makes the open flight read its ratings once, a closed one never', async () => {
    const { did, all, said, asked, settle, document } = await openRated(
        flight(['a', 'b']),
        combined(4.25),
    );
    const data = did.topics['traderoutes-data'];
    const own = did.topics['traderoutes:member'];
    const before = asked(READ_RATINGS).length;
    assert.equal(before, 1);
    all.today = combined(2);
    data.onChanged([]);
    await settle();
    assert.equal(asked(READ_RATINGS).length, before + 1);
    assert.match(said(), /rating\.bugs[^:]*: 2/);

    document.getElementById('flight-layer').fire('close');
    data.onChanged([]);
    own.onChanged(['reports']);
    own.onResync();
    await settle();
    assert.equal(asked(READ_RATINGS).length, before + 1);
});

test('the ratings a flight was planned with never come back, not even without a further read', async () => {
    const state = flight(['a', 'b']);
    const page = await openRated(state, combined(4.25), null);
    const { held, signal, said, answers } = page;
    assert.doesNotMatch(said(), /4,3/);
    answers[READ_RATINGS] = () => ({ status: 500, body: {} });
    held.state = later(ratedFlight(state, combined(4.25)), { undoSteps: 1, routeCounter: 5 });
    await signal();
    assert.match(said(), /rating\.bugs[^:]*: rating\.none/);
    assert.doesNotMatch(said(), /4,3/);
});

/** Takes the danger of the first stop from a flight. */
const undangerous = (state) => {
    const [first, ...others] = state.route.stops;
    return { ...state, route: { ...state.route, stops: [{ ...first, danger: null }, ...others] } };
};

test('a rating the flight lost goes without a further read, and the others stay those of today', async () => {
    const state = flight(['a', 'b']);
    const page = await openRated(state, combined(4.25), combined(2));
    const { held, signal, said, asked } = page;
    const before = asked(READ_RATINGS).length;
    for (const minute of [1, 2]) {
        held.state = later(undangerous(ratedFlight(state, combined(4.25))), {}, minute);
        await signal();
        assert.match(said(), /rating\.danger[^:]*: rating\.none/);
        assert.match(said(), /rating\.bugs[^:]*: 2/);
        assert.doesNotMatch(said(), /4,3/);
    }
    assert.equal(asked(READ_RATINGS).length, before);

    held.state = ratedFlight(state, combined(4.25));
    await signal();
    assert.match(said(), /rating\.danger[^:]*: 2/);
    assert.doesNotMatch(said(), /4,3/);
});

test('a rating the flight misses stays the one of a later read, whatever the flight does then', async () => {
    const state = flight(['a', 'b']);
    const { held, signal, said, did, all, settle } = await openRated(state, null, combined(2));
    assert.match(said(), /rating\.danger[^:]*: 2/);
    held.state = later(ratedFlight(state, null), { undoSteps: 1 });
    await signal();
    assert.match(said(), /rating\.danger[^:]*: 2/);

    held.state = later(ratedFlight(state, combined(4.25)), { undoSteps: 2 }, 2);
    await signal();
    held.state = later(ratedFlight(state, null), { undoSteps: 1 }, 3);
    await signal();
    assert.match(said(), /rating\.danger[^:]*: rating\.none/);
    all.today = combined(3);
    did.topics['traderoutes-data'].onChanged([]);
    await settle();
    held.state = later(ratedFlight(state, null), { undoSteps: 2 }, 4);
    await signal();
    assert.match(said(), /rating\.danger[^:]*: 3/);
});

test('a rating an undo takes back is read once more, as enough members may stand for it', async () => {
    const state = flight(['a', 'b']);
    const page = await openRated(state, null, combined(2));
    const { held, signal, said, asked } = page;
    const planned = (rating, routeCounter) => {
        held.state = later(ratedFlight(state, rating), { routeCounter }, routeCounter);
        return signal();
    };
    await planned(combined(4.25), 1);
    const before = asked(READ_RATINGS).length;
    await planned(null, 2);
    assert.match(said(), /rating\.danger[^:]*: 2/);
    assert.match(said(), /rating\.bugs[^:]*: 2/);
    assert.equal(asked(READ_RATINGS).length, before + 1);

    held.state = later(held.state, { step: 1 }, 3);
    await signal();
    held.state = later(held.state, { step: 0 }, 4);
    await signal();
    assert.equal(asked(READ_RATINGS).length, before + 1);
});

test('ratings a plan loses one after the other are read once', async () => {
    const state = flight(['a', 'b']);
    const page = await openRated(state, combined(4.25), combined(2));
    const { held, signal, said, asked } = page;
    const before = asked(READ_RATINGS).length;
    held.state = later(undangerous(ratedFlight(state, combined(4.25))), { routeCounter: 1 });
    await signal();
    assert.equal(asked(READ_RATINGS).length, before + 1);
    held.state = later(ratedFlight(state, null), { routeCounter: 1 }, 2);
    await signal();
    assert.equal(asked(READ_RATINGS).length, before + 1);
    assert.match(said(), /rating\.danger[^:]*: 2/);
    assert.match(said(), /rating\.bugs[^:]*: rating\.none/);
});

test('a trade that left and returns without its rating at the same terminals is read once more', async () => {
    const state = ratedFlight(flight(['a', 'b']), combined(4.25));
    const page = await openRated(state, combined(4.25), combined(2));
    const { held, signal, view, asked, press } = page;
    const [first, ...others] = state.route.stops;
    const [bought] = first.trades;
    const planned = (trades, routeCounter) => {
        const plan = { ...state.route, stops: [{ ...first, trades }, ...others] };
        held.state = later(state, { routeCounter, route: plan }, routeCounter);
        return signal();
    };
    const before = asked(READ_RATINGS).length;
    await planned([], 1);
    assert.equal(asked(READ_RATINGS).length, before);
    await planned([{ ...bought, availability: null }], 2);
    assert.equal(asked(READ_RATINGS).length, before + 1);
    await press('[data-flight-act="adjust"]');
    assert.match(view().textContent, /rating\.availability<2\|/);
});

test('a rating goes with the answer to an own step that no longer shows it', async () => {
    const state = flight(['a', 'b', 'c']);
    const moved = later(undangerous(ratedFlight(state, combined(4.25))), { step: 1 });
    const page = await openRated(state, combined(4.25), combined(2), {
        [`POST ${FLIGHT}/flight-1/position`]: () => ({ body: moved }),
    });
    assert.match(page.said(), /rating\.danger[^:]*: 2/);
    await page.press('[data-flight-act="on"]');
    page.answers[`POST ${FLIGHT}/flight-1/position`] = () => ({
        body: later(moved, { step: 0 }, 2),
    });
    await page.press('[data-flight-act="back"]');
    assert.match(page.said(), /rating\.danger[^:]*: rating\.none/);
    assert.match(page.said(), /rating\.bugs[^:]*: 2/);
});

test('a flight that is read again keeps the ratings of today, not those it was planned with', async () => {
    const state = flight(['a', 'b']);
    const { held, signal, said } = await openRated(state, combined(4.25), combined(2));
    assert.match(said(), /rating\.bugs[^:]*: 2/);
    held.state = later(ratedFlight(state, combined(4.25)), { undoSteps: 1 });
    await signal();
    assert.match(said(), /rating\.bugs[^:]*: 2/);
    assert.doesNotMatch(said(), /4,3/);
});

test('a new step shows from its top, unless the timeline was opened meanwhile', async () => {
    const state = flight(['a', 'b', 'c'], { step: 1, stepCounter: 1 });
    const answers = [open(), open()];
    let sent = 0;
    const page = await openFlight(state, {
        [`POST ${FLIGHT}/flight-1/position`]: () => answers[sent++].answer,
    });
    const body = () => page.view().querySelector('[data-flight-body]');
    const shown = [];
    body().scrollIntoView = (options) => shown.push(options);
    const arrive = (nth, step) =>
        answers[nth].arrive({ body: later(state, { step, stepCounter: step }, step) });

    await page.press('[data-flight-act="on"]');
    body().scrollTop = 300;
    await arrive(0, 2);
    assert.deepEqual([page.document.activeElement.id, body().scrollTop], ['flight-step', 0]);
    assert.deepEqual(shown, [{ block: 'start' }]);

    await page.press('[data-flight-act="on"]');
    await page.press('[data-flight-act="adjust"]');
    body().scrollTop = 300;
    shown.length = 0;
    await arrive(1, 3);
    assert.equal(body().scrollTop, 300);
    assert.deepEqual(shown, []);
});

test("a reader's view carries no enabled write control", async () => {
    const { module, document } = await openFlight(null);
    const state = flight(['a', 'b']);
    const store = { flight: state, listen: () => () => {} };
    const host = document.createElement('div');
    document.body.append(host);
    new module.FlightView(host, {
        store,
        choices: { terminal: () => undefined, commodity: () => undefined, shipName: () => 'Rosi' },
        rights: () => ({ fly: false, abandon: false }),
        ratings: { read: async () => null, report: () => {} },
    });
    assert.match(host.textContent, /flight\.readOnly/);
    const boxes = host.querySelectorAll('input');
    assert.equal(boxes.length, 1);
    assert.ok(boxes.every((box) => box.disabled));
    assert.ok(host.querySelector('[data-flight-act="on"]') === null);
    assert.ok(host.querySelector('[data-flight-act="back"]') === null);
});
