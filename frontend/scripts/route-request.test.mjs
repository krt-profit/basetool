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

/**
 * Tests of the planner's working request (REQ-TRADE-017 to REQ-TRADE-027, REQ-TRADE-048,
 * REQ-TRADE-073): a fresh form, reading one back, its rules, its summaries and what the browser
 * keeps.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { CHOICES, load, SHIPS } from './route-harness.mjs';

const {
    RouteChoices,
    RouteHistory,
    chooseObjective,
    chooseRoundTrip,
    draftOf,
    firstGap,
    freshDraft,
    groupSummary,
    isStored,
    computedRoute,
    keyOf,
    marginOf,
    readForm,
    readWork,
    requestSummary,
    sameConnection,
    sameDraft,
    stateOf,
    storeForm,
    storeWork,
    workOf,
} = load(
    ['route-choices', 'route-summary', 'route-work', 'route-restore'],
    [
        'RouteChoices',
        'RouteHistory',
        'chooseObjective',
        'chooseRoundTrip',
        'draftOf',
        'firstGap',
        'freshDraft',
        'groupSummary',
        'isStored',
        'computedRoute',
        'keyOf',
        'marginOf',
        'readForm',
        'readWork',
        'requestSummary',
        'sameConnection',
        'sameDraft',
        'stateOf',
        'storeForm',
        'storeWork',
        'workOf',
    ],
);

/** Opens a storage of its own. */
function storage() {
    const held = new Map();
    const opened = {
        held,
        getItem: (key) => held.get(key) ?? null,
        setItem: (key, value) => held.set(key, value),
    };
    return Object.assign(() => opened, { held });
}

const choices = new RouteChoices(CHOICES, SHIPS);

test('a fresh form asks for three stops with every place and way of loading', () => {
    const draft = freshDraft();

    assert.equal(draft.maxStops, 3);
    assert.equal(draft.objective, 'PROFIT_PER_HOUR');
    assert.equal(draft.places.locationKinds.length, 4);
    assert.equal(draft.places.loadingModes.length, 3);
    assert.equal(draft.commodities.illegalAllowed, false);
});

test('a request of the backend reads back whole, and what it leaves out is the fresh value', () => {
    const draft = draftOf({
        ships: [{ shipTypeId: 'cutlass' }],
        maxStops: 5,
        timeLimitMinutes: 90,
        places: { starSystemIds: ['pyro'], monitoring: 'MONITORED' },
        offers: null,
    });

    assert.equal(draft.maxStops, 5);
    assert.equal(draft.timeLimitMinutes, 90);
    assert.deepEqual(draft.places.starSystemIds, ['pyro']);
    assert.equal(draft.places.loadingModes.length, 3);
    assert.equal(draft.offers.maxDanger, null);
});

test('a stored value of another kind is left out', () => {
    assert.deepEqual(draftOf({ maxStops: 'many', ships: 'none' }), freshDraft());
});

test('another objective drops the limit of the one before', () => {
    const draft = freshDraft();
    chooseObjective(draft, 'MAX_PROFIT');
    draft.timeLimitMinutes = 60;
    chooseObjective(draft, 'FASTEST');
    draft.minimumProfit = 1000;

    assert.equal(draft.timeLimitMinutes, null);
    chooseObjective(draft, 'PROFIT_PER_HOUR');
    assert.equal(draft.minimumProfit, null);
});

test('a round trip has no end of its own', () => {
    const draft = freshDraft();
    draft.endTerminalId = 'a';
    chooseRoundTrip(draft, true);

    assert.equal(draft.endTerminalId, null);
});

test('the first gap keeps a request from being sent', () => {
    const draft = freshDraft();
    assert.equal(firstGap(draft), 'ships');
    draft.ships.push({ shipTypeId: 'cutlass' });
    assert.equal(firstGap(draft), null);
    chooseObjective(draft, 'FASTEST');
    assert.equal(firstGap(draft), 'minimumProfit');
    draft.minimumProfit = 1;
    draft.places.locationKinds = [];
    assert.equal(firstGap(draft), 'locationKinds');
    draft.places.locationKinds = ['CITY'];
    draft.places.loadingModes = [];
    assert.equal(firstGap(draft), 'loadingModes');
    draft.places.loadingModes = ['AUTO_LOAD'];
    draft.maxStops = 2;
    draft.forcedTerminalIds = ['a', 'b'];
    draft.startTerminalId = 'a';
    assert.equal(firstGap(draft), null);
    draft.startTerminalId = 'c';
    assert.equal(firstGap(draft), 'terminals');
});

test('the order inside a list of ids makes no other request, the order of the ships does', () => {
    const one = draftOf({
        forcedTerminalIds: ['a', 'b'],
        ships: [{ shipTypeId: 'x' }],
    });
    const other = draftOf({
        forcedTerminalIds: ['b', 'a'],
        ships: [{ shipTypeId: 'x', count: 1 }],
    });

    assert.ok(sameDraft(one, other));
    other.plannedRuns = 2;
    assert.ok(!sameDraft(one, other));
});

test('a jump connection is the same from either end', () => {
    const there = { gatewayOrbitId: 'g', otherGatewayOrbitId: 'h' };

    assert.ok(sameConnection(there, { gatewayOrbitId: 'h', otherGatewayOrbitId: 'g' }));
    assert.ok(!sameConnection(there, { gatewayOrbitId: 'h', otherGatewayOrbitId: 'i' }));
});

test('each group sums up its values', () => {
    const draft = draftOf({
        ships: [{ hangarShipId: 'mine' }],
        roundTrip: true,
        startTerminalId: 'a',
        objective: 'MAX_PROFIT',
        timeLimitMinutes: 1_500,
        places: {
            starSystemIds: ['pyro'],
            locationKinds: ['CITY'],
            refuellingOnly: true,
        },
        forcedTerminalIds: ['b'],
        excludedTerminalIds: ['c'],
        avoided: { connections: [{}], starSystemIds: ['x', 'y'] },
        commodities: { includedIds: ['gold'], illegalAllowed: true },
        offers: { maxDanger: 2.5, minAvailabilityPercent: 70 },
        plannedRuns: 3,
    });
    const line = (group) => groupSummary(group, draft, choices);

    assert.equal(line('ships'), 'Rosi (Hull C)');
    assert.match(line('route'), /summary\.stops<3\|.*roundTrip.*summary\.start<Terminal a\|/);
    assert.match(line('objective'), /objective\.MAX_PROFIT.*summary\.timeLimit<1\.500\|/);
    assert.match(line('places'), /^Pyro · kind\.CITY.*refuelling/);
    assert.doesNotMatch(line('places'), /mode\./);
    assert.match(line('terminals'), /summary\.forced<1\|.*summary\.excluded<1\|/);
    assert.match(line('jumps'), /summary\.connections\.one<1\|.*summary\.systems<2\|/);
    assert.match(line('commodities'), /summary\.included<1\|.*summary\.illegal/);
    assert.match(line('offers'), /summary\.danger<2,5\|.*summary\.availability<70\|.*runs<3\|/);
});

test('the line of the collapsed box names ships, stops and objective', () => {
    const draft = draftOf({ ships: [{ shipTypeId: 'cutlass', count: 2 }] });

    assert.match(
        requestSummary(draft, choices),
        /^convoy<2\|.* · summary\.stops<3\|.* · objective\.PROFIT_PER_HOUR/,
    );
});

test('the tab keeps its working state', () => {
    const tab = storage();
    const work = {
        ...workOf(freshDraft()),
        job: { id: 'job', status: 'COMPLETED' },
        shown: 2,
    };
    work.asked = freshDraft();
    work.edits[2] = new RouteHistory(50);
    work.edits[2].add({
        job: { id: 'edit' },
        index: 0,
        asked: null,
        what: 'removed',
        how: 'replan',
    });
    storeWork(tab, work);

    assert.deepEqual(readWork(tab, 50), work);
    assert.equal(readWork(storage(), 50), null);
});

test('a tab shows its last edit step, any other the computed route', () => {
    const work = { ...workOf(freshDraft()), job: { id: 'job' }, shown: 1 };
    work.edits[1] = new RouteHistory(50);
    work.edits[1].add({
        job: { id: 'edit' },
        index: 0,
        asked: null,
        what: 'removed',
        how: 'replan',
    });

    assert.equal(keyOf(computedRoute(stateOf(work))), 'edit:0');
    assert.equal(keyOf(computedRoute(stateOf(work, 0))), 'job:0');
    work.saved.push('job:1');
    assert.equal(isStored(work), false);
    work.edits[1].undo();
    assert.equal(isStored(work), true);
    assert.equal(stateOf(workOf(freshDraft())), null);
});

test('the form keeps its last values without the avoided places', () => {
    const browser = storage();
    storeForm(browser, draftOf({ maxStops: 5, avoided: { starSystemIds: ['pyro'] } }));

    assert.equal(readForm(browser).maxStops, 5);
    assert.deepEqual(readForm(browser).avoided.starSystemIds, []);
});

test('a storage that refuses leaves a fresh form', () => {
    const refusing = () => {
        throw new Error('no storage');
    };
    storeForm(refusing, freshDraft());

    assert.deepEqual(readForm(refusing), freshDraft());
    assert.equal(readWork(refusing, 50), null);
});

test('a stored plan without a commodity limit stays unlimited, a new form starts at three', () => {
    const request = freshDraft();
    delete request.commodities.maxDistinctCommodities;
    const kept = storage();
    storeForm(kept, request);
    storeWork(kept, workOf(request));
    assert.equal(readForm(kept).commodities.maxDistinctCommodities, 3);
    assert.equal(readWork(kept, 50).draft.commodities.maxDistinctCommodities, 3);
    const work = { ...workOf(request), job: { id: 'job' }, asked: request };
    work.edits[0] = new RouteHistory(50);
    work.edits[0].add({ asked: request, job: { id: 'edit' } });
    storeWork(kept, work);
    const tab = readWork(kept, 50);
    assert.equal(tab.draft.commodities.maxDistinctCommodities, 0);
    assert.equal(tab.asked.commodities.maxDistinctCommodities, 0);
    assert.equal(tab.edits[0].current().asked.commodities.maxDistinctCommodities, 0);
});

test('the per-ship commodity limit starts at three and survives both stores including unlimited', () => {
    assert.equal(freshDraft().commodities.maxDistinctCommodities, 3);
    for (const limit of [0, 1, 5]) {
        const draft = draftOf({ commodities: { maxDistinctCommodities: limit } });
        assert.equal(sameDraft(draft, freshDraft()), false);
        const kept = storage();
        storeForm(kept, draft);
        storeWork(kept, workOf(draft));
        assert.equal(readForm(kept).commodities.maxDistinctCommodities, limit);
        assert.equal(readWork(kept, 50).draft.commodities.maxDistinctCommodities, limit);
        const summary = groupSummary('commodities', draft, choices);
        if (limit === 0) assert.match(summary, /summary\.unlimited/);
        else assert.ok(summary.includes(`summary.commodityLimit<${limit}|`));
    }
});

test('a fresh form plans with five percent of safety margin, and zero stays zero', () => {
    assert.equal(freshDraft().safetyMarginPercent, 5);
    assert.equal(draftOf({ maxStops: 4 }).safetyMarginPercent, 5);
    assert.equal(draftOf({ safetyMarginPercent: 0 }).safetyMarginPercent, 0);
    assert.equal(draftOf({ safetyMarginPercent: 12 }).safetyMarginPercent, 12);
    assert.equal(sameDraft(draftOf({ safetyMarginPercent: 0 }), freshDraft()), false);

    const kept = storage();
    storeForm(kept, draftOf({ safetyMarginPercent: 0 }));
    assert.equal(readForm(kept).safetyMarginPercent, 0);
});

test('the margin of a request that names none is the one of a fresh form', () => {
    assert.equal(marginOf({}), 5);
    assert.equal(marginOf(null), 5);
    assert.equal(marginOf({ safetyMarginPercent: 0 }), 0);
});

test('the summary names the margin only when it is not the usual one', () => {
    const summed = (safetyMarginPercent) => {
        const draft = draftOf({ safetyMarginPercent });
        return [groupSummary('offers', draft, choices), requestSummary(draft, choices)];
    };

    for (const text of summed(5)) assert.doesNotMatch(text, /summary\.margin/);
    for (const text of summed(0)) assert.match(text, /summary\.margin<0\|/);
    for (const text of summed(10)) assert.match(text, /summary\.margin<10\|/);
});
