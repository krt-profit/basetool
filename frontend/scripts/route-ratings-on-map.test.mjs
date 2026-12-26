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
 * Tests of the ratings in the place details of the starmap (REQ-TRADE-196): who sees them, what they
 * say and how a member reports.
 */

import assert from 'node:assert/strict';
import { bundleModule } from './flatten-module.mjs';
import { object, open, OVERVIEW, SYSTEM } from './starmap-page-harness.mjs';

const VIEW = bundleModule('traderoute/starmap-route.js', {
    '/js/kernel/krt-fetch.js': 'export const krtFetch = window.krtFetch;',
    '/js/kernel/krt-html.js': `export const krtHtml = (...parts) => window.krtHtml(...parts);
krtHtml.set = (...parts) => window.krtHtml.set(...parts);`,
    '/js/kernel/krt-live-sync.js': 'export const krtLiveSync = window.liveSync;',
    '/js/kernel/krt-map-extensions.js':
        'export const extendMap = (start) => window.mapExtensions.push(start);',
    '/js/traderoute/rating-report.js':
        'export const openReportDialog = (...asked) => window.reports.push(asked);',
});
const SETUP = `window.reports = [];
window.krtRouteI18n = new Proxy({}, { get: (_t, key) => \`\${String(key)}<{0}|{1}>\` });`;

const RATINGS = '/api/proxy/trade-routes/ratings';
const BODY = 'starmap-details-body';
const HEAD = 'starmap-details-head';

const DANGER = { scale: 'DANGER', placeId: 'market' };
const BUGS = { scale: 'BUGS', terminalId: 'tdd' };
const GOLD = { scale: 'AVAILABILITY', terminalId: 'tdd', commodityId: 'gold', side: 'PURCHASE' };
const aggregate = (rated, value, conclusive = true) => ({
    object: rated,
    value,
    members: 4,
    ageDays: 2,
    conclusive,
});

const ANSWER = {
    ratings: [aggregate(DANGER, 3.5), aggregate(BUGS, 2, false), aggregate(GOLD, 85)],
    own: [{ object: BUGS, value: 4, reportedAt: new Date().toISOString() }],
    reportable: [GOLD, { ...GOLD, commodityId: 'untraded' }],
    rules: [],
};

/** Refuses a read. */
const refused = (status) => Promise.reject(Object.assign(new Error('refused'), { status }));

/** Opens the page over a market and an outpost without a terminal. */
const openMarket = ({ readRoute, ...options }) =>
    open({
        scripts: [SETUP, VIEW],
        overview: () => OVERVIEW,
        readSystem: () =>
            Promise.resolve({
                ...SYSTEM,
                objects: [
                    ...SYSTEM.objects,
                    object('market', 'STATION', [0, 7_000_000, 0], { tradeCount: 1 }),
                    object('camp', 'OUTPOST', [0, 9_000_000, 0], { tradeCount: 0 }),
                ],
            }),
        readPlace: (what) =>
            Promise.resolve(
                what === 'market/trade'
                    ? {
                          terminals: [
                              {
                                  id: 'tdd',
                                  name: 'TDD',
                                  offers: [
                                      { materialId: 'gold', name: 'Gold', buyPrice: 5 },
                                      { materialId: 'tin', name: 'Tin', sellPrice: 6 },
                                  ],
                              },
                          ],
                      }
                    : {},
            ),
        readRoute,
        readObject: (id) => Promise.resolve({ id, systemId: 'stanton' }),
        address: '?object=market&tab=trade',
        ...options,
    });

/** The requests for ratings. */
const reads = (page) => page.asked.filter((url) => url.startsWith(RATINGS));

{
    const page = await openMarket({ readRoute: () => Promise.resolve(ANSWER) });
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*3,5/);
    assert.match(
        page.element(HEAD).markup,
        /href="&#x2F;trade-routes&#x2F;ratings&#x2F;places&#x2F;market"/,
    );
    const { markup } = page.element(BODY);
    assert.match(markup, /rating\.bugs[^]*<strong>2<[^]*marker\.fewReports/);
    assert.match(markup, /marker\.own/, 'the own report stands beside them');
    assert.match(markup, /report\.side\.PURCHASE[^]*85.%/);
    assert.match(markup, /report\.side\.SALE[^]*rating\.none/, 'a side without a report says so');
    assert.ok(reads(page).at(-1).endsWith('?terminalId=tdd'));

    await page.click(BODY, { mapReport: 'tdd' });
    const [[title, asks, onSent]] = page.window.reports;
    assert.match(title, /report\.title\.stop/);
    assert.deepEqual(
        JSON.parse(JSON.stringify(asks.map(({ objects }) => objects))),
        [[DANGER], [BUGS], [GOLD]],
        'the dialog offers every scale and only what the terminal trades',
    );
    assert.match(asks[2].nameOf(asks[2].objects[0]), /^Gold · report\.side\.PURCHASE/);
    const before = reads(page).length;
    onSent();
    await page.rest();
    assert.equal(reads(page).length, before + 1, 'a sent report shows at once');

    await page.changed('traderoutes-data', ['data']);
    assert.equal(reads(page).length, before + 2, 'new data shows by itself');
}

for (const status of [403, 404]) {
    const page = await openMarket({ readRoute: () => refused(status) });
    assert.doesNotMatch(page.element(HEAD).markup + page.element(BODY).markup, /rating\./);
    assert.match(page.element(BODY).markup, /Gold/, 'the prices stand as before');
    const asked = reads(page).length;
    await page.click('starmap-list', { mapId: 'camp' });
    await page.click('starmap-list', { mapId: 'market' });
    assert.equal(reads(page).length, asked, 'a refused member is not asked for again');
}

{
    let answer = Promise.resolve(ANSWER);
    const page = await openMarket({ readRoute: () => answer });
    answer = refused(404);
    await page.changed('traderoutes-data', ['data']);
    assert.doesNotMatch(
        page.element(HEAD).markup + page.element(BODY).markup,
        /rating\./,
        'switching the tool off takes them away',
    );
}

{
    const page = await openMarket({
        readRoute: () => Promise.resolve(ANSWER),
        address: '?object=camp',
    });
    assert.equal(reads(page).length, 0, 'a place without a terminal reads none');
    assert.doesNotMatch(page.element(HEAD).markup, /rating\./);
}
