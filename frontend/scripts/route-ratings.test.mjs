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

/** Tests of the member ratings on their pages and at the stops (REQ-TRADE-115 to REQ-TRADE-131). */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { CHOICES, load, stop, trade } from './route-harness.mjs';

const {
    RatingAnswers,
    RouteChoices,
    RoutePicks,
    RouteRatings,
    StopRatings,
    askMarkup,
    asksOfStop,
    beginAsk,
    compareSortValues,
    latestRatings,
    ownReport,
    placeCards,
    placeCells,
    placesOf,
    rated,
    reportRows,
    sendReports,
    shownPlaces,
    sortValue,
    stackedBar,
} = load(
    ['rating-pages', 'route-ratings', 'route-choices', 'route-picks', '../kernel/krt-table-sort'],
    [
        'RatingAnswers',
        'RouteChoices',
        'RoutePicks',
        'RouteRatings',
        'StopRatings',
        'askMarkup',
        'asksOfStop',
        'beginAsk',
        'compareSortValues',
        'latestRatings',
        'ownReport',
        'placeCards',
        'placeCells',
        'placesOf',
        'rated',
        'reportRows',
        'sendReports',
        'shownPlaces',
        'sortValue',
        'stackedBar',
    ],
);

const NOW = Date.parse('2026-05-10T08:00:00Z');

/** Builds a terminal of the choices. */
const terminal = (id, extra = {}) => ({
    id,
    name: `Terminal ${id}`,
    placeId: `place-${id}`,
    placeName: `Place ${id}`,
    bodyName: 'Hurston',
    starSystemId: 'stanton',
    starSystemName: 'Stanton',
    locationKind: 'CITY',
    ...extra,
});

/** Builds an aggregate. */
const aggregate = (object, value, extra = {}) => ({
    object,
    value,
    members: 4,
    ageDays: 2,
    distribution: null,
    ...extra,
});

const DANGER_A = { scale: 'DANGER', placeId: 'place-a' };
const BUGS_A = { scale: 'BUGS', terminalId: 'a' };
const GOLD_A = { scale: 'AVAILABILITY', terminalId: 'a', commodityId: 'gold', side: 'PURCHASE' };

/** Lists where the links of a markup lead. */
const addresses = (text) =>
    [...text.matchAll(/href="([^"]*)"/g)].map(([, href]) => href.replaceAll('&#x2F;', '/'));

/** Builds the choices over terminals. */
const choicesOf = (terminals) => new RouteChoices({ ...CHOICES, terminals }, {});

test('two terminals of one place are one row, an unlinked terminal is a place of its own', () => {
    const places = placesOf([
        terminal('a'),
        terminal('b', { placeId: 'place-a', placeName: 'Place a' }),
        terminal('c', { placeId: null, placeName: null }),
    ]);

    assert.deepEqual(
        places.map(({ key, name, terminals }) => [key, name, terminals.length]),
        [
            ['place-a', 'Place a', 2],
            ['c', 'Terminal c', 1],
        ],
    );
    const ratings = new StopRatings({ ratings: [aggregate(DANGER_A, 3.5)] });
    const text = places.map((place) => String(placeCells(place, ratings))).join('');
    assert.match(text, /3,5/);
    assert.match(text, /rating\.unplaced/);
    assert.ok(addresses(text).includes('/trade-routes/ratings/places/c'));
    assert.deepEqual(
        [...text.matchAll(/data-map-object="([^"]*)" data-map-name="([^"]*)"/g)].map(
            ([, ...parts]) => parts,
        ),
        [['place-a', 'Place a']],
        'only a place on the map has room for its symbol',
    );
});

test('a place without a counting report sorts last in both directions', () => {
    const places = placesOf([terminal('a'), terminal('b'), terminal('c')]);
    const ratings = new StopRatings({
        ratings: [aggregate(DANGER_A, 2), aggregate({ scale: 'DANGER', placeId: 'place-c' }, 4)],
    });
    const sorted = (dir) =>
        places
            .toSorted((left, right) =>
                compareSortValues(
                    sortValue(left, 'danger', ratings),
                    sortValue(right, 'danger', ratings),
                    dir,
                ),
            )
            .map(({ key }) => key.replace('place-', ''))
            .join('');

    assert.equal(sorted('desc'), 'cab');
    assert.equal(sorted('asc'), 'acb');
});

test('a place sorts by the worst terminal, and the toggles pick by system and kind', () => {
    const places = placesOf([
        terminal('a'),
        terminal('b', { placeId: 'place-a' }),
        terminal('c', { starSystemId: 'pyro', locationKind: 'OUTPOST' }),
    ]);
    const ratings = new StopRatings({
        ratings: [aggregate(BUGS_A, 2), aggregate({ scale: 'BUGS', terminalId: 'b' }, 5)],
    });

    assert.equal(sortValue(places[0], 'bugs', ratings), 5);
    assert.equal(sortValue(places[1], 'bugs', ratings), null);
    const keys = (systems, kinds) =>
        shownPlaces(places, { systems: new Set(systems), kinds: new Set(kinds) }).map(
            ({ key }) => key,
        );
    assert.deepEqual(keys([], []), ['place-a', 'place-c']);
    assert.deepEqual(keys(['pyro'], []), ['place-c']);
    assert.deepEqual(keys(['pyro'], ['CITY']), []);
});

test('an aggregate shows its members and its age in days, a missing one that the reports are too few', () => {
    const text = String(rated('danger', aggregate(DANGER_A, 3.25)));

    assert.match(text, /3,3|3,2/);
    assert.match(text, /rating\.members&lt;4\||rating\.members<4\|/);
    assert.match(String(rated('bugs', null)), /rating\.none/);
    assert.match(String(rated('danger', aggregate(DANGER_A, 3, { ageDays: 0 }))), /rating\.today/);
});

test('the shares of an availability follow each other in one bar', () => {
    const text = String(
        stackedBar(GOLD_A, [
            { value: 100, percent: 50 },
            { value: 50, percent: 20 },
            { value: 0, percent: 30 },
        ]),
    );

    assert.deepEqual(
        [...text.matchAll(/meter__fill--(\w+)" data-krtm-width="(\d+)"/g)].map(
            ([, tone, width]) => [tone, width],
        ),
        [
            ['success', '50'],
            ['warning', '20'],
            ['danger', '30'],
        ],
    );
});

test('a value without its distribution says from how many members on that is shown', () => {
    const [place] = placesOf([terminal('a')]);
    const cards = (distribution) =>
        String(
            placeCards(place, {
                ratings: new StopRatings({
                    ratings: [DANGER_A, BUGS_A, GOLD_A].map((object) =>
                        aggregate(object, 3, { distribution }),
                    ),
                    reportable: [GOLD_A],
                    minimumMembers: 3,
                    distributionMembers: 5,
                }),
                choices: choicesOf([terminal('a')]),
                admin: false,
            }),
        );
    const lines = (text) => text.match(/data-testid="rating-no-shares"/g)?.length ?? 0;

    const without = cards(null);
    assert.equal(lines(without), 3);
    assert.match(without, /rating\.noShares(&lt;|<)5\|/);
    assert.match(without, /rating\.members(&lt;|<)4\|/);
    assert.doesNotMatch(without, /meter__fill|rating-shares/);

    const spread = cards([{ value: 100, percent: 100 }]);
    assert.equal(lines(spread), 0);
    assert.match(spread, /rating-shares/);
    assert.match(spread, /meter__fill--success/);
});

test('the own report shows its value with its age in calendar days', () => {
    const report = { object: DANGER_A, value: 4, reportedAt: '2026-05-09T23:30:00Z' };

    const text = String(ownReport(report, '', NOW));
    assert.match(text, /marker\.own/);
    assert.match(text, /scale\.DANGER\.4/);
    assert.match(text, /rating\.age\.one/);
    assert.equal(ownReport(null), null);
});

test('the page of a place shows an own report before an aggregate counts it', () => {
    const [place] = placesOf([terminal('a')]);
    const view = (admin) => ({
        ratings: new StopRatings({
            own: [{ object: BUGS_A, value: 5, reportedAt: '2026-05-10T07:00:00Z' }],
            ratings: [aggregate(DANGER_A, 3)],
            reportable: [GOLD_A],
        }),
        choices: choicesOf([terminal('a')]),
        admin,
    });
    const text = String(placeCards(place, view(false)));

    assert.match(text, /marker\.own[^]*scale\.BUGS\.5/);
    assert.match(text, /data-rating-goods="a"/);
    assert.doesNotMatch(text, /data-rating-reset/);
    const admin = String(placeCards(place, view(true)));
    assert.deepEqual(
        [...admin.matchAll(/data-rating-reset="([^"]*)"/g)].map(([, key]) => key),
        ['DANGER:place-a:::'],
    );
});

test('an unlinked terminal takes no danger report', () => {
    const lone = terminal('a', { placeId: null, placeName: null });
    const text = String(
        placeCards(placesOf([lone])[0], {
            ratings: new StopRatings({}),
            choices: choicesOf([lone]),
            admin: true,
        }),
    );

    assert.match(text, /place\.unplaced/);
    assert.doesNotMatch(text, /data-rating-report="DANGER/);
});

test('a row of the own reports names the object, the weight and the button that deletes it', () => {
    const text = String(
        reportRows([
            {
                id: 'r1',
                object: GOLD_A,
                objectName: 'Terminal a',
                commodityName: 'Gold',
                value: 50,
                reportedAt: '2026-05-09T10:00:00Z',
                weightPercent: 82,
                countsUntil: '2026-06-06T10:00:00Z',
            },
        ]),
    );

    assert.match(text, /Terminal a · Gold · report\.side\.PURCHASE/);
    assert.match(text, /82 %/);
    assert.match(text, /data-rating-delete="r1"/);
});

/** A stop at terminal a that buys gold. */
const SHOWN = stop('a', [trade('PURCHASE')]);

test('rating a stop asks for danger, bugs and each planned commodity, each optional', () => {
    const asks = asksOfStop(SHOWN, terminal('a'));

    assert.deepEqual(
        asks.map(({ objects }) => objects[0].scale),
        ['DANGER', 'BUGS', 'AVAILABILITY'],
    );
    const unlinked = asksOfStop(SHOWN, terminal('a', { placeId: null }));
    assert.deepEqual(
        unlinked.map(({ objects }) => objects[0].scale),
        ['BUGS', 'AVAILABILITY'],
    );
    const answers = new RatingAnswers(asks);
    assert.deepEqual(answers.reports(), []);
    answers.toggle(0, 4);
    answers.toggle(0, 4);
    answers.toggle(2, 0);
    assert.deepEqual(answers.reports(), [{ object: GOLD_A, value: 0 }]);
    assert.equal(String(askMarkup(answers)).match(/aria-pressed="true"/g).length, 1);
});

test('two filled scales send two reports, and a refused one is kept', async () => {
    const answers = new RatingAnswers(asksOfStop(SHOWN, terminal('a')));
    answers.toggle(0, 4);
    answers.toggle(1, 2);
    const sent = [];
    const write =
        (refusedAt) =>
        async ({ url, payload }) => {
            sent.push([url, payload.object.scale, payload.value]);
            return { ok: sent.length !== refusedAt };
        };

    assert.equal(await sendReports(write(0), answers.reports(), false), 2);
    assert.deepEqual(sent, [
        ['/api/proxy/trade-routes/ratings', 'DANGER', 4],
        ['/api/proxy/trade-routes/ratings', 'BUGS', 2],
    ]);
    sent.length = 0;
    const reports = answers.reports();
    const stored = await sendReports(write(2), reports, false);
    answers.forget(reports.slice(0, stored));
    assert.deepEqual(
        answers.reports().map(({ object }) => object.scale),
        ['BUGS'],
    );
});

test('an answer that was taken back or changed while it was sent takes no other one along', () => {
    const answers = new RatingAnswers(asksOfStop(SHOWN, terminal('a')));
    answers.toggle(0, 4);
    answers.toggle(1, 2);
    answers.toggle(2, 50);
    const sent = answers.reports();
    answers.toggle(0, 4);
    answers.toggle(1, 3);
    answers.forget(sent.slice(0, 2));

    assert.deepEqual(
        answers.reports().map(({ object, value }) => [object.scale, value]),
        [
            ['BUGS', 3],
            ['AVAILABILITY', 50],
        ],
    );
});

test('a picked commodity is the one that is reported', () => {
    const spice = { ...GOLD_A, commodityId: 'spice' };
    const answers = new RatingAnswers([
        { title: 'x', objects: [GOLD_A, spice], nameOf: ({ commodityId }) => commodityId },
    ]);
    answers.pick(0, 1);
    answers.toggle(0, 100);

    assert.deepEqual(answers.reports(), [{ object: spice, value: 100 }]);
    assert.match(String(askMarkup(answers)), /<option value="1" selected>spice/);
});

test('a route stop shows the own report once it was read, and reads once per set of stops', async () => {
    const reads = [];
    let drawn = 0;
    const own = { object: GOLD_A, value: 0, reportedAt: new Date().toISOString() };
    const ratings = new RouteRatings(
        { addEventListener: () => {} },
        choicesOf([terminal('a')]),
        {
            read: async (ids) => {
                reads.push(ids);
                return new StopRatings({ own: [own] });
            },
            report: () => {},
        },
        () => {
            drawn += 1;
            ratings.follow([SHOWN], { asked: 0 });
        },
    );
    ratings.follow([SHOWN], { asked: 0 });
    assert.doesNotMatch(String(ratings.at(SHOWN, 0)), /marker\.own/);
    await new Promise((resolve) => setImmediate(resolve));

    assert.deepEqual(reads, [['a']]);
    assert.equal(drawn, 1);
    const text = String(ratings.at(SHOWN, 0));
    assert.match(text, /marker\.own[^]*Gold: scale\.AVAILABILITY\.0/);
    assert.match(text, /data-route-rate="0"/);
    assert.deepEqual(addresses(text), ['/trade-routes/ratings/places/place-a']);
});

/** Shows routes that call at terminal a; the reads of their ratings are answered by hand. */
function rateRoutes() {
    Object.assign(latestRatings, new latestRatings.constructor());
    const open = [];
    let drawn = 0;
    const ratings = new RouteRatings(
        { addEventListener: () => {} },
        choicesOf([terminal('a')]),
        { read: () => new Promise((...ends) => open.push(ends)), report: () => {} },
        () => {
            drawn += 1;
        },
    );
    const settle = () => new Promise((resolve) => setImmediate(resolve));
    return {
        reads: () => open.length,
        draws: () => drawn,
        refresh: () => void ratings.refresh(),
        show: (stops, limits, asked = 0, latest = asked) => {
            ratings.follow(stops, { asked, latest });
            return ratings.complete({ stops }, limits).stops[0];
        },
        answer: async (...given) => {
            open.at(-1)[0](new StopRatings({ ratings: given }));
            await settle();
        },
        answerNth: async (nth, ...given) => {
            open[nth][0](new StopRatings({ ratings: given }));
            await settle();
        },
        fail: async (status = 503) => {
            open.at(-1)[1](Object.assign(new Error('failed'), { status }));
            await settle();
        },
    };
}

/** Builds the stops of a route as the backend sends them with their ratings. */
const ratedStops = ({ danger = null, bugs = null, availability = null }, violations = []) => [
    stop('a', [trade('PURCHASE', { availability })], { danger, bugs, violations }),
];

/** Names the values of a completed stop. */
const valuesOf = ({ danger, bugs, trades: [{ availability }] }) =>
    [danger, bugs, availability].map((rating) => rating?.value ?? null);

test('of the route and the reads of its ratings the one asked for last counts as a whole', async () => {
    const came = { danger: aggregate(DANGER_A, 4), bugs: aggregate(BUGS_A, 4.2) };
    const before = beginAsk();
    const { show, answer, fail, refresh, reads } = rateRoutes();
    assert.deepEqual(valuesOf(show(ratedStops(came), {}, before)), [4, 4.2, null]);
    await answer(aggregate(BUGS_A, 3.5), aggregate(GOLD_A, 60));
    assert.deepEqual(valuesOf(show(ratedStops(came), {}, before)), [null, 3.5, 60]);
    const later = beginAsk();
    assert.deepEqual(valuesOf(show(ratedStops(came), {}, later)), [4, 4.2, null]);
    assert.deepEqual(valuesOf(show(ratedStops(came), {}, before)), [null, 3.5, 60]);
    assert.equal(reads(), 1);

    refresh();
    await fail();
    assert.deepEqual(valuesOf(show(ratedStops(came), {}, before)), [null, 3.5, 60]);
    refresh();
    await answer(aggregate(BUGS_A, 2));
    assert.deepEqual(valuesOf(show(ratedStops(came), {}, later)), [null, 2, null]);
});

test('a route over other terminals and back finds what was read before', async () => {
    const came = { bugs: aggregate(BUGS_A, 4.2) };
    const { show, answer, fail } = rateRoutes();
    show(ratedStops(came));
    await answer();
    show([stop('b', [])]);
    await fail();
    assert.deepEqual(valuesOf(show(ratedStops(came))), [null, null, null]);
    await fail();
    assert.deepEqual(valuesOf(show(ratedStops(came))), [null, null, null]);
});

test('a view draws what another one read once its own read ends without news', async () => {
    const { show, fail, draws } = rateRoutes();
    show(ratedStops({}));
    latestRatings.take(new StopRatings({ ratings: [aggregate(BUGS_A, 2)] }), beginAsk(), ['a']);
    await fail();
    assert.equal(draws(), 1);
    assert.deepEqual(valuesOf(show(ratedStops({}))), [null, 2, null]);
});

/** Builds an answer with ratings and the member's own report on an object. */
const readOf = (object, value, reported) =>
    new StopRatings({
        ratings: [aggregate(object, value)],
        own: [{ object, value: reported, reportedAt: '2026-05-09T10:00:00Z' }],
    });

test('an own report on a commodity is the one of the last read over its terminal', () => {
    Object.assign(latestRatings, new latestRatings.constructor());
    latestRatings.take(readOf(GOLD_A, 60, 50), beginAsk(), ['a']);
    latestRatings.take(readOf(BUGS_A, 2, 1), beginAsk(), ['b']);

    assert.equal(latestRatings.ownOf(GOLD_A).value, 50);
    assert.equal(latestRatings.ownOf(BUGS_A).value, 1);
    assert.equal(latestRatings.ownOf(DANGER_A), null);
});

test('a rating without a route is known once a read asked for it, and forgotten with all others', () => {
    Object.assign(latestRatings, new latestRatings.constructor());
    const objects = [DANGER_A, BUGS_A, GOLD_A];
    const values = () =>
        objects.map((object) => {
            const rating = latestRatings.ratingOf(object);
            return rating ? rating.value : rating;
        });
    assert.deepEqual(values(), [undefined, undefined, undefined]);
    latestRatings.take(readOf(BUGS_A, 2, 1), beginAsk(), ['b']);
    assert.deepEqual(values(), [null, 2, undefined]);
    latestRatings.take(readOf(GOLD_A, 60, 50), beginAsk(), ['a']);
    assert.deepEqual(values(), [null, null, 60]);

    const late = beginAsk();
    latestRatings.forget();
    assert.deepEqual(values(), [undefined, undefined, undefined]);
    latestRatings.take(readOf(GOLD_A, 60, 50), late, ['a']);
    assert.deepEqual(values(), [undefined, undefined, undefined]);
    assert.equal(latestRatings.ownOf(GOLD_A), null);
    latestRatings.take(readOf(GOLD_A, 70, 50), beginAsk(), ['a']);
    assert.deepEqual(values(), [null, null, 70]);
});

test('a route from before the ratings were refused does not bring its own ones back', () => {
    Object.assign(latestRatings, new latestRatings.constructor());
    const came = aggregate(GOLD_A, 90);
    const old = beginAsk();
    assert.equal(latestRatings.pick(came, old, GOLD_A), came);
    latestRatings.take(new StopRatings({}), beginAsk(), ['a']);
    assert.equal(latestRatings.pick(came, old, GOLD_A), null);

    latestRatings.refuse(beginAsk());
    assert.equal(latestRatings.pick(came, old, GOLD_A), undefined);
    assert.equal(latestRatings.pick(came, old, BUGS_A), undefined);
    assert.equal(latestRatings.pick(came, beginAsk(), GOLD_A), came);
    latestRatings.forget();
    assert.equal(latestRatings.pick(came, old, GOLD_A), undefined, 'dropping them changes nothing');
});

test('a route keeps the ratings it came with when the page drops those it read', () => {
    Object.assign(latestRatings, new latestRatings.constructor());
    const came = aggregate(GOLD_A, 90);
    const old = beginAsk();
    latestRatings.take(new StopRatings({}), beginAsk(), ['a']);
    latestRatings.forget();
    assert.equal(latestRatings.pick(came, old, GOLD_A), came);
});

test('a refusal that comes after a newer answer changes nothing', () => {
    Object.assign(latestRatings, new latestRatings.constructor());
    const late = beginAsk();
    latestRatings.take(readOf(GOLD_A, 60, 50), beginAsk(), ['a']);
    latestRatings.refuse(late);
    assert.equal(latestRatings.ratingOf(GOLD_A).value, 60);
});

test('a route asked for before a refusal came does not show its ratings', () => {
    Object.assign(latestRatings, new latestRatings.constructor());
    const [refused, meanwhile] = [beginAsk(), beginAsk()];
    latestRatings.refuse(refused);
    assert.equal(latestRatings.pick(aggregate(GOLD_A, 90), meanwhile, GOLD_A), undefined);
});

test('a read that began after a refused one counts although it answers later', () => {
    Object.assign(latestRatings, new latestRatings.constructor());
    const [refused, late] = [beginAsk(), beginAsk()];
    latestRatings.refuse(refused);
    latestRatings.take(readOf(GOLD_A, 60, 50), late, ['a']);
    assert.equal(latestRatings.ratingOf(GOLD_A).value, 60);
});

for (const status of [403, 404]) {
    test(`a view that is refused the ratings with ${status} shows none`, async () => {
        const came = { danger: aggregate(DANGER_A, 4), availability: aggregate(GOLD_A, 85) };
        const { show, fail, refresh, answer, draws } = rateRoutes();
        assert.deepEqual(valuesOf(show(ratedStops(came))), [4, null, 85]);
        await fail(status);
        assert.equal(draws(), 1);
        assert.deepEqual(valuesOf(show(ratedStops(came))), [null, null, null]);
        refresh();
        await answer(aggregate(DANGER_A, 3));
        assert.deepEqual(valuesOf(show(ratedStops(came))), [3, null, null]);
    });
}

test('a flight whose last state came after a refusal shows the ratings it was planned with', async () => {
    const came = ratedStops({ danger: aggregate(DANGER_A, 4) });
    const { show, fail, refresh, answer } = rateRoutes();
    show(came);
    await fail(404);
    const latest = beginAsk();
    assert.deepEqual(valuesOf(show(came, {}, 0, latest)), [4, null, null]);
    refresh();
    await answer(aggregate(DANGER_A, 3));
    assert.deepEqual(
        valuesOf(show(came, {}, 0, beginAsk())),
        [3, null, null],
        'a read counts more',
    );
});

test('a read asked for earlier changes nothing when it answers late', async () => {
    const { show, answerNth, refresh } = rateRoutes();
    show(ratedStops({}));
    refresh();
    await answerNth(1, aggregate(BUGS_A, 2), aggregate(GOLD_A, 60));
    await answerNth(0, aggregate(BUGS_A, 4.5), aggregate(GOLD_A, 90));
    assert.deepEqual(valuesOf(show(ratedStops({}))), [null, 2, 60]);
});

test('what a stop breaks by its ratings is judged by those beside it', async () => {
    const limits = { maxDanger: 3, maxBugs: 3 };
    const stops = ratedStops({ bugs: aggregate(BUGS_A, 4.2) }, ['BUGS', 'EXCLUDED']);
    const { show, answer, refresh } = rateRoutes();
    assert.deepEqual(show(stops, limits).violations, ['BUGS', 'EXCLUDED']);
    await answer(aggregate(DANGER_A, 3.1), aggregate(BUGS_A, 3));
    assert.deepEqual(show(stops, limits).violations, ['EXCLUDED', 'DANGER']);
    refresh();
    await answer();
    assert.deepEqual(show(stops, limits).violations, ['EXCLUDED']);
});

test('without the limits a violation stays only while its rating is no better', async () => {
    const stops = ratedStops({ bugs: aggregate(BUGS_A, 4.2) }, ['BUGS', 'EXCLUDED']);
    const { show, answer, refresh } = rateRoutes();
    const after = async (...given) => {
        refresh();
        await answer(...given);
        return show(stops).violations;
    };
    assert.deepEqual(show(stops).violations, ['BUGS', 'EXCLUDED']);
    assert.deepEqual(await after(aggregate(BUGS_A, 4.2)), ['BUGS', 'EXCLUDED']);
    assert.deepEqual(await after(aggregate(BUGS_A, 5)), ['BUGS', 'EXCLUDED']);
    assert.deepEqual(await after(aggregate(BUGS_A, 4.1)), ['EXCLUDED']);
    assert.deepEqual(await after(aggregate(DANGER_A, 5)), ['EXCLUDED']);
});

test('a chosen terminal of the request leads to the page of its place, a commodity nowhere', () => {
    const chips = ['forced', 'included'].map((name) => ({ getAttribute: () => name }));
    const form = { querySelectorAll: () => chips };
    const picks = new RoutePicks(form, choicesOf([terminal('a')]));

    picks.renderChips({
        forcedTerminalIds: ['a', 'gone'],
        commodities: { includedIds: ['gold'] },
    });

    assert.deepEqual(addresses(String(chips[0].innerHTML)), [
        '/trade-routes/ratings/places/place-a',
        '#krt-icon-close',
        '#krt-icon-close',
    ]);
    assert.deepEqual(addresses(String(chips[1].innerHTML)), ['#krt-icon-close']);
});

test('a faulty commodity and the bug scale carry different names in both languages', () => {
    for (const language of ['de', 'en']) {
        const bundle = readFileSync(
            new URL(`../src/main/resources/messages_${language}.properties`, import.meta.url),
            'utf8',
        );
        const text = (key) => bundle.match(new RegExp(`^traderoute\\.page\\.${key}=(.+)$`, 'm'))[1];
        assert.equal(text('scale\\.BUGS'), 'Bugs');
        assert.doesNotMatch(text('warning\\.BUGGY'), /bug/i);
    }
});
