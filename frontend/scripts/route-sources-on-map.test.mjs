/**
 * Tests that every page with a route leads to the starmap with its stops and state, and back
 * (REQ-TRADE-188).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { FLIGHT, openFlight as openFlightPage } from './flight-page.mjs';
import { BODY, flying, ID, openFlight as openMap, ROUTE } from './map-flight-harness.mjs';
import { summary, tab as openMission, unit } from './mission-page.mjs';
import { job, route, stop, trade } from './route-harness.mjs';
import { openPage, READS } from './route-page.mjs';

const API = '/api/proxy/trade-routes';
const REQUEST = { ships: [{ shipTypeId: 'cutlass', count: 1, reservedScu: 0 }], maxStops: 3 };
const [SAVED, UNIT, MISSION, MISSION_ROUTE] = [2, 3, 4, 5].map(
    (digit) => `00000000-0000-0000-0000-00000000000${digit}`,
);
const MISSION_ROUTES = `/api/proxy/missions/${MISSION}/trade-routes`;

/** Where the terminals of the tests stand on the map. */
const PLACES = { a: 'lorville', b: 'twin-a', c: 'twin-b' };

/** Builds a route over terminals that buys and sells an amount of its own. */
const trip = (ids, scu) =>
    route(
        ids.map((id, index) =>
            stop(
                id,
                [trade(index === ids.length - 1 ? 'SALE' : 'PURCHASE', { scu, scuPerShip: [scu] })],
                { placeId: PLACES[id] },
            ),
        ),
    );

const PLAN = trip(['a', 'b'], 11);
const OTHER = trip(['b', 'c'], 12);
const EDITED = trip(['c', 'a', 'b'], 13);

/** Builds an ended job with these routes. */
const ended = (id, routes) => job(routes, { id, request: REQUEST });

/** The state a tab keeps of routes whose shown one was edited. */
const editedWork = (id, routes, shown, extra = {}) => ({
    draft: REQUEST,
    asked: REQUEST,
    job: ended(id, routes),
    shown,
    edits: {
        [shown]: {
            steps: [
                {
                    job: ended('edit', [EDITED]),
                    index: 0,
                    asked: REQUEST,
                    what: 'optimised',
                    how: 'replan',
                },
            ],
            dropped: 0,
            at: 1,
        },
    },
    ...extra,
});

/** Opens the planner, whose jobs the backend still holds. */
const planner = ({ answers = {}, ...page } = {}) =>
    openPage({
        templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
        entry: 'trade-routes-planner',
        root: 'route-planner',
        answers: { ...READS, ...answers },
        ...page,
    });

/** Opens the page of a unit route or of a shared one at its address. */
const storedPage = (path, data, open, opened) =>
    openPage({
        templates: ['stored-route', 'fragments/route-dialogs'],
        entry: 'trade-route-page',
        root: 'route-stored',
        path,
        data,
        answers: { ...READS, [`POST ${API}/${open}`]: () => ({ status: 202, body: opened }) },
    });

/** Names the terminals in a text, in their order. */
const terminals = (text) => text.match(/Terminal [a-c]\b/g) ?? [];

/** The stops a page lists: the name of each and all it says about it. */
const stopsOf = ({ document }, within = '#route-result') =>
    document.querySelectorAll(`${within} .trade-stop`).map((entry) => ({
        name: terminals(entry.querySelector('.trade-stop__name').textContent)[0],
        text: entry.textContent,
    }));

/** The map as the member finds it at an address, with what the tab of a page kept. */
async function mapAt(address, { page, state = null, readRoute } = {}) {
    const kept = page?.tab.getItem('starmap_tab_routes');
    const map = await openMap(state, {
        address: address.replace('/starmap', ''),
        tab: new Map(kept ? [['starmap_tab_routes', kept]] : []),
        ...(readRoute ? { readRoute } : {}),
    });
    const list = () => map.element(BODY).markup.replaceAll('&#x2F;', '/');
    return {
        ...map,
        list,
        back: () => /href="([^"]*)" data-map-route-page/.exec(list())?.[1],
        stops: () =>
            list()
                .split('<li')
                .slice(1)
                .map((entry) => ({
                    name: terminals(entry)[0],
                    amounts: entry.match(/\d+ SCU/g) ?? [],
                    current: /^[^>]* aria-current="step"/.test(entry),
                })),
    };
}

/** Whether the map lists the stops of the page with their amounts. */
function sameStops(map, stops) {
    assert.equal(map.element(ROUTE).hidden, false);
    assert.deepEqual(
        map.stops().map(({ name }) => name),
        stops.map(({ name }) => name),
    );
    map.stops().forEach(({ amounts }, index) => {
        assert.equal(amounts.length, 1);
        assert.ok(stops[index].text.includes(amounts[0]), `${amounts[0]} at stop ${index + 1}`);
    });
}

/** Follows the button of a page to the map. */
async function onMap(page) {
    await page.press('[data-route-action="map"]');
    assert.equal(page.did.addresses.at(-1), '/starmap', 'the route is in no address');
    return mapAt('/starmap', { page });
}

/** Whether the planner shows the same stops to a member who comes back to it. */
async function plannerAgain(page, jobs) {
    const again = await planner({
        work: page.kept(),
        answers: Object.fromEntries(
            jobs.map((held) => [`GET ${API}/jobs/${held.id}`, () => ({ body: held })]),
        ),
    });
    assert.deepEqual(stopsOf(again), stopsOf(page));
}

test('a computed result opens with its alternatives and the edits of the shown one', async () => {
    const work = editedWork('found', [PLAN, OTHER], 1);
    const page = await planner({
        work,
        answers: { [`GET ${API}/jobs/found`]: () => ({ body: work.job }) },
    });
    const stops = stopsOf(page);
    assert.deepEqual(
        stops.map(({ name }) => name),
        ['Terminal c', 'Terminal a', 'Terminal b'],
    );

    const map = await onMap(page);
    sameStops(map, stops);
    assert.equal(map.back(), '/trade-routes');
    await map.click(BODY, { mapRouteChoice: '0' });
    await page.press('[data-route-tab="0"]');
    sameStops(map, stopsOf(page));
    await plannerAgain(page, [work.job]);
});

test('a saved route opens from its page as edited there and from the list as stored', async () => {
    const opened = ended('open', [PLAN]);
    const saved = { id: SAVED, name: 'Saved gold', note: null, contentVersion: 1 };
    const fresh = await planner({
        data: { savedRoute: SAVED },
        answers: {
            [`POST ${API}/saved/${SAVED}/open`]: () => ({
                status: 202,
                body: { job: opened, route: saved },
            }),
        },
    });
    const plain = await onMap(fresh);
    sameStops(plain, stopsOf(fresh));
    assert.match(plain.element('starmap-route-title').textContent, /Saved gold/);

    const { source } = fresh.kept();
    const page = await planner({
        work: editedWork('open', [PLAN], 0, { source }),
        answers: { [`GET ${API}/jobs/open`]: () => ({ body: opened }) },
    });
    const map = await onMap(page);
    sameStops(map, stopsOf(page));
    assert.deepEqual(
        map.stops().map(({ name }) => name),
        ['Terminal c', 'Terminal a', 'Terminal b'],
    );
    assert.match(map.element('starmap-route-title').textContent, /Saved gold/);
    assert.equal(map.back(), '/trade-routes');
    await plannerAgain(page, [opened]);

    const listed = await mapAt(`/starmap?savedRoute=${SAVED}`, {
        readRoute: async () => ({ summary: saved, plan: PLAN }),
    });
    sameStops(listed, stopsOf(fresh));
    assert.equal(listed.back(), `/trade-routes?saved=${SAVED}`);
});

test('a route behind a code opens without the code in an address', async () => {
    const path = '/trade-routes/code/ABCDEFGH';
    const page = await storedPage(path, { code: 'ABCDEFGH' }, 'shared/open', {
        name: 'Shared gold',
        code: 'ABCDEFGH',
        sharedAt: '2026-01-01T10:00:00Z',
        job: ended('open', [PLAN]),
    });
    const map = await onMap(page);
    sameStops(map, stopsOf(page));
    assert.match(map.element('starmap-route-title').textContent, /Shared gold/);
    assert.equal(map.back(), path);
    assert.ok(map.visited.every((address) => !address.includes('ABCDEFGH')));
});

test('a unit route opens from its page and from the list', async () => {
    const path = `/trade-routes/unit/${UNIT}`;
    const stored = { id: UNIT, name: 'Unit gold', contentVersion: 1, unit: { id: 'alpha' } };
    const page = await storedPage(path, { unitRoute: UNIT }, `unit/${UNIT}/open`, {
        route: stored,
        job: ended('open', [PLAN]),
    });
    const map = await onMap(page);
    sameStops(map, stopsOf(page));
    assert.match(map.element('starmap-route-title').textContent, /Unit gold/);
    assert.equal(map.back(), path);

    const listed = await mapAt(`/starmap?unitRoute=${UNIT}`, {
        readRoute: async () => ({ summary: stored, plan: PLAN }),
    });
    sameStops(listed, stopsOf(page));
    assert.equal(listed.back(), path);
});

/** Opens the tab of a mission's routes with the plan of its one route, which may be flown. */
async function missionPlan(flight = null) {
    const own = `${MISSION_ROUTES}/${MISSION_ROUTE}`;
    const listed = {
        ...summary(3, MISSION_ROUTE),
        flies: flight !== null,
        flown: flight !== null,
    };
    const stored = { summary: listed, plan: PLAN };
    const routes = { routesVersion: 1, limit: 10, units: [unit('alpha')], chains: [] };
    const { page } = await openMission({
        missionId: MISSION,
        answers: {
            [`GET ${MISSION_ROUTES}`]: () => ({ body: { ...routes, routes: [listed] } }),
            [`GET ${own}`]: () => ({ body: stored }),
            [`GET ${own}/flight`]: () => (flight ? { body: flight } : { status: 204 }),
        },
    });
    await page.press('[data-mission-open]');
    return { page, stored };
}

test('a mission route opens with its binding plan', async () => {
    const { page, stored } = await missionPlan();
    const link = page.document
        .querySelectorAll(`[data-mission-route="${MISSION_ROUTE}"] a`)
        .map((each) => each.getAttribute('href'))
        .find((href) => href.startsWith('/starmap?mission='));
    assert.equal(link, `/starmap?mission=${MISSION}&missionRoute=${MISSION_ROUTE}`);

    const map = await mapAt(link, {
        readRoute: async (url) =>
            url === MISSION_ROUTES ? { routes: [stored.summary] } : structuredClone(stored),
    });
    assert.ok(map.asked.includes(`${MISSION_ROUTES}/${MISSION_ROUTE}`));
    sameStops(map, stopsOf(page, '[data-panel-shown]'));
    assert.equal(map.back(), `/missions/${MISSION}?tab=routes`);
});

/** Whether the map shows the convoy at the second stop of a flight, as its page does. */
function atSecondStop(map, view) {
    assert.equal(view.querySelector('#flight-step').textContent, 'Terminal b');
    assert.match(view.textContent, /flight\.position<2\|3>/);
    assert.deepEqual(
        map.stops().map(({ name, current }) => [name, current]),
        [
            ['Terminal a', false],
            ['Terminal b', true],
            ['Terminal c', false],
        ],
    );
}

test("the member's running flight opens at its step", async () => {
    const state = flying({ step: 2 });
    const page = await openFlightPage(state, { [`GET ${FLIGHT}`]: () => ({ body: state }) });
    const link = page.view().querySelector('.flight-map .btn').getAttribute('href');
    assert.equal(link, `/starmap?flight=${ID}`);

    const map = await mapAt(link, { state });
    atSecondStop(map, page.view());
    assert.equal(map.back(), '/trade-routes#flight');
});

test('the running flight of a mission route opens at its step', async () => {
    const state = flying({
        step: 2,
        sourceKind: 'MISSION',
        sourceName: 'Gold run',
        mission: {
            missionId: MISSION,
            missionRouteId: MISSION_ROUTE,
            unitIds: ['alpha'],
            flies: true,
            manages: false,
        },
    });
    const { page } = await missionPlan(state);
    const card = page.document.querySelector('[data-panel-flight]');
    const link = card.querySelector('a').getAttribute('href');
    assert.equal(link, `/starmap?mission=${MISSION}&missionFlight=${MISSION_ROUTE}`);
    await page.press('[data-panel-actions] [data-mission-flight="join"]');

    const map = await mapAt(link, { state });
    atSecondStop(map, page.document.getElementById('flight-layer-content'));
    assert.equal(map.back(), `/missions/${MISSION}?tab=routes`);
});
