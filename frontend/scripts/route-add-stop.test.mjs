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

/** Tests of adding a stop: the ranking panel, the terminal search and the buttons (REQ-TRADE-053). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { miniDocument } from './mini-dom.mjs';
import { CHOICES, job, load, route, SHIPS, stop, trade } from './route-harness.mjs';

const names = [
    'CandidatePanel',
    'RouteChoices',
    'RouteHistory',
    'draftOf',
    'editMarkup',
    'isAppended',
    'readChosen',
    'terminalList',
    'terminalsFor',
    'violationsOf',
];
const {
    CandidatePanel,
    RouteChoices,
    RouteHistory,
    draftOf,
    editMarkup,
    isAppended,
    readChosen,
    terminalList,
    terminalsFor,
    violationsOf,
} = load(
    [
        'route-choices',
        'route-history',
        'route-request',
        'route-candidate-panel',
        'route-terminal-search',
        'route-edit-controls',
    ],
    names,
);

const choices = new RouteChoices(CHOICES, SHIPS);
const terminal = (extra) => ({
    id: 'x',
    name: 'X',
    locationKind: 'CITY',
    loadingModes: ['AUTO_LOAD'],
    refuelling: false,
    starSystemId: 'stanton',
    ...extra,
});

const over = (ids, extra) =>
    route(
        ids.map((id) => stop(id, [])),
        extra,
    );
const candidate = (id) => ({ stop: stop(id, []), rank: 1, figures: { profit: 1 } });

/** Builds a storage of a browser tab. */
function tab() {
    const held = new Map();
    return () => ({
        getItem: (key) => held.get(key) ?? null,
        setItem: (key, value) => held.set(key, value),
    });
}

/** Stands in for an element whose markup a test reads as text. */
const textRoot = () => ({ innerHTML: '', addEventListener: () => {}, querySelector: () => null });

/** Builds a panel whose job answers at once. */
function panel(candidates, { storage = tab(), answers, root = textRoot() } = {}) {
    const asked = [];
    const waiting = answers ?? [{ ok: true, body: job([], { result: { candidates } }) }];
    const drawn = new CandidatePanel(root, choices, {
        fetch: {
            write: async ({ payload, onError }) => {
                asked.push(payload);
                const answer = waiting.shift() ?? { ok: true, body: {} };
                if (!answer.ok) onError(answer.status, answer.body, { headers: new Map() });
                return answer;
            },
        },
        later: () => 0,
        cancel: () => {},
        storage,
    });
    return { drawn, root, asked };
}

const ask = (extra = {}) => ({
    edit: { base: { jobId: 'job', routeIndex: 0 }, stops: [] },
    position: 2,
    request: draftOf(null),
    taken: new Set(['a']),
    appended: true,
    holdable: true,
    stops: 2,
    ships: 1,
    verb: 'candidate.append',
    ...extra,
});

const settle = () => new Promise((resolve) => setImmediate(resolve));
const both = { now: { profit: 1 }, upToHere: [candidate('b')], withOnwardFlight: [candidate('c')] };
const click = (dataset) => ({
    target: { closest: () => ({ dataset, hasAttribute: () => false }) },
});

test('the panel opens on the onward flight and holds the earlier cargo', async () => {
    const { drawn, root, asked } = panel(both);
    drawn.show(ask());
    await settle();

    assert.equal(asked[0].holdEarlierCargo, true);
    assert.match(String(root.innerHTML), /Terminal c/);
    assert.doesNotMatch(String(root.innerHTML), /Terminal b/);
    drawn.press(click({ routeKey: 'upToHere' }));
    assert.match(String(root.innerHTML), /Terminal b/);
    assert.equal(asked.length, 1);
});

test('the switch ranks anew and keeps its value in the tab', async () => {
    const storage = tab();
    const { drawn, asked } = panel(both, { storage });
    drawn.show(ask());
    await settle();
    drawn.press(click({ routeHold: 'false' }));
    await settle();

    assert.equal(asked[1].holdEarlierCargo, false);
    assert.equal(drawn.holds(), false);
    assert.equal(readChosen(storage).hold, false);
    assert.deepEqual(readChosen(tab()), { key: 'withOnwardFlight', hold: true });
});

test('the found terminals leave the focus on the switch that asked for them', async () => {
    const page = miniDocument('<div id="panel"></div>');
    const root = page.getElementById('panel');
    const { drawn } = panel(both, { root });
    drawn.show(ask());
    root.querySelector('[data-route-hold="true"]').focus();
    await settle();

    assert.match(root.textContent, /Terminal c/);
    assert.ok(page.activeElement === root.querySelector('[data-route-hold="true"]'));
});

test('a stop right before the end terminal buys for that terminal', async () => {
    const buying = { ...candidate('b'), stop: stop('b', [trade('PURCHASE')]) };
    const shown = async (extra) => {
        const { drawn, root } = panel({ upToHere: [buying], withOnwardFlight: null });
        drawn.show(ask({ request: draftOf({ endTerminalId: 'c' }), ...extra }));
        await settle();
        return String(root.innerHTML);
    };

    assert.match(await shown({}), /candidate\.buysFor&lt;Terminal c\|/);
    assert.match(await shown({ appended: false, holdable: false }), /candidate\.buys&lt;/);
});

test('one ranking alone names its reason', async () => {
    const alone = { upToHere: [candidate('b')], withOnwardFlight: null };
    const reasons = [
        [{ roundTrip: true }, /candidate\.one\.roundTrip/],
        [{ endTerminalId: 'c' }, /candidate\.one\.end/],
        [{}, /candidate\.one\.limit&lt;10/],
    ];
    for (const [request, reason] of reasons) {
        const { drawn, root } = panel(alone);
        drawn.show(ask({ request: draftOf(request) }));
        await settle();
        assert.match(String(root.innerHTML), reason);
        assert.doesNotMatch(String(root.innerHTML), /data-route-key/);
    }
    const { drawn, root } = panel(alone);
    drawn.show(ask({ appended: false, holdable: false }));
    await settle();
    assert.doesNotMatch(String(root.innerHTML), /candidate\.one|data-route-hold/);
});

test('the objective names its limit and how far the route is', async () => {
    const lines = [
        [{ objective: 'MAX_PROFIT', timeLimitMinutes: 60 }, /candidate\.limit&lt;1 h/],
        [{ objective: 'FASTEST', minimumProfit: 5 }, /candidate\.minimum&lt;1 aUEC\|5 aUEC/],
        [{ objective: 'FASTEST', minimumProfit: 1 }, /candidate\.minimum\.reached/],
    ];
    for (const [request, line] of lines) {
        const { drawn, root } = panel(both);
        drawn.show(ask({ request: draftOf(request) }));
        await settle();
        assert.match(String(root.innerHTML), line);
    }
});

test('an expired base is ranked without it', async () => {
    const answers = [
        { ok: false, status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED' } },
        { ok: true, body: job([], { result: { candidates: both } }) },
    ];
    const { drawn, root, asked } = panel(both, { answers });
    const renewed = { request: draftOf(null), stops: [] };
    drawn.show(ask({ renewed }));
    await settle();

    assert.deepEqual(asked[1].edit, renewed);
    assert.match(String(root.innerHTML), /Terminal c/);
});

test('a terminal names every filter it fails', () => {
    const request = draftOf({
        places: {
            starSystemIds: ['pyro'],
            locationKinds: ['OUTPOST'],
            loadingModes: ['LOADING_DOCK'],
            refuellingOnly: true,
            armisticeOnly: true,
            monitoring: 'UNMONITORED',
        },
        offers: { maxDanger: 2, maxBugs: 2 },
        excludedTerminalIds: ['x'],
        avoided: { starSystemIds: ['stanton'] },
    });
    const high = { value: 4, conclusive: true };

    assert.deepEqual(
        violationsOf(terminal({ monitored: true, danger: high, bugs: high }), request),
        [
            'STAR_SYSTEM',
            'LOCATION_KIND',
            'LOADING_MODE',
            'REFUELLING',
            'ARMISTICE',
            'MONITORING',
            'DANGER',
            'BUGS',
            'EXCLUDED',
            'AVOIDED',
        ],
    );
    assert.deepEqual(violationsOf(terminal(), draftOf(null)), []);
    const few = draftOf({ offers: { maxDanger: 2 } });
    assert.deepEqual(violationsOf(terminal({ danger: { value: 4, conclusive: false } }), few), []);
});

test('the search finds terminals by every word and marks those on the route', () => {
    assert.deepEqual(
        terminalsFor(choices, ' terminal  B ').map(({ id }) => id),
        ['b'],
    );
    assert.deepEqual(terminalsFor(choices, '  '), []);
    const excluded = draftOf({ excludedTerminalIds: ['b'] });
    const text = String(
        terminalList(choices.terminals, excluded, new Set(['a']), 'candidate.insert'),
    );

    assert.match(
        text,
        /data-route-take="a" aria-label="[^"]*Terminal a" disabled>candidate\.taken/,
    );
    assert.match(text, /marker\.violates&lt;violation\.EXCLUDED/);
});

test('a stop is appended behind the last one or before a fixed end', () => {
    assert.equal(isAppended(over(['a', 'b']), 2, null), true);
    assert.equal(isAppended(over(['a', 'b']), 1, null), false);
    assert.equal(isAppended(over(['a', 'b']), 1, 'b'), true);
    assert.equal(isAppended(over(['a', 'b', 'a'], { roundTrip: true }), 2, null), true);
});

test('the buttons that add a stop follow the route and its limit', () => {
    const markup = (shown, endTerminalId = null) =>
        editMarkup(shown, {
            history: new RouteHistory(50),
            locked: false,
            searchStops: 6,
            routeStops: 4,
            endTerminalId,
        });
    const gaps = ({ gap }) => [0, 1, 2, 3].map((position) => String(gap(position) ?? ''));

    const open = gaps(markup(over(['a', 'b'])));
    assert.equal(open[0], '');
    assert.match(open[1], /\+ insert&lt;/);
    assert.match(open[2], /\+ insert\.append&lt;/);
    const ended = gaps(markup(over(['a', 'b']), 'b'));
    assert.match(ended[1], /insert\.append/);
    assert.equal(ended[2], '');
    const round = gaps(markup(over(['a', 'b', 'a'], { roundTrip: true })));
    assert.match(round[2], /insert\.append/);
    assert.equal(round[3], '');
    const full = markup(over(['a', 'b', 'c', 'a'], { roundTrip: true }));
    assert.match(String(full.gap(1)), / disabled title="insert\.full&lt;4/);
    assert.match(full.full, /insert\.full\.hint/);
});
