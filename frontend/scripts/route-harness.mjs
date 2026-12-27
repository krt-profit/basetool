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

/** Loads modules of the route pages into the node tests and builds the data they work on. */

import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';

/** Texts that name their key and show every value they are filled with. */
export const TEXTS = new Proxy({}, { get: (_target, key) => `${String(key)}<{0}|{1}>` });

/**
 * Loads modules and hands out some of their exports.
 *
 * @param {string[]} modules the modules below `static/js/traderoute`, without their ending
 * @param {string[]} names the names to hand out
 * @param {Record<string, string>} [stubs] what stands in for a module, by its asset path
 * @returns {Record<string, any>} the exports by name
 */
export function load(modules, names, stubs = {}) {
    globalThis.MutationObserver = class {
        observe() {}

        takeRecords() {
            return [];
        }
    };
    globalThis.window = {
        krtRouteI18n: TEXTS,
        krtI18nText: (value) => value,
        addEventListener: () => {},
    };
    globalThis.document = {
        documentElement: { lang: 'de' },
        addEventListener: () => {},
        querySelectorAll: () => [],
        getElementById: () => null,
    };
    const source = bundleModule(
        modules.map((name) => `traderoute/${name}.js`),
        stubs,
    );
    return vm.runInThisContext(
        `(({ ${names.join(', ')} }) => ({ ${names.join(', ')} }))(${source})`,
    );
}

/** Ratings of a route's stops that show nothing. */
export const NO_RATINGS = { at: () => '' };

/** The limits of a request. */
export const LIMITS = {
    ships: 10,
    searchStops: 6,
    shortSearchStops: 5,
    routeStops: 10,
    timeLimitMinutes: 100_000,
    savedRoutes: 50,
    historySteps: 50,
    deadlineSeconds: 60,
    means: { least: 1, most: 4.5, step: 0.5 },
    availabilities: { least: 10, most: 90, step: 10 },
};

/** What a request can name in the tests. */
export const CHOICES = {
    dataVersion: 'v1',
    limits: LIMITS,
    starSystems: [
        { id: 'stanton', name: 'Stanton' },
        { id: 'pyro', name: 'Pyro' },
    ],
    connections: [],
    categories: [],
    terminals: ['a', 'b', 'c'].map((id) => ({
        id,
        name: `Terminal ${id}`,
        locationKind: 'CITY',
        refuelling: true,
        armistice: false,
        monitored: true,
    })),
    commodities: [
        { id: 'gold', name: 'Gold', illegal: false, warnings: [] },
        { id: 'spice', name: 'Spice', illegal: true, warnings: ['EXPLOSIVE'] },
    ],
};

/** The ships of the tests. */
export const SHIPS = {
    own: [
        {
            id: 'mine',
            name: 'Rosi',
            typeName: 'Hull C',
            shipTypeId: 'hull',
            outfit: { scu: 4608, scuEstimated: false, refusal: null, drive: 'KNOWN' },
        },
    ],
    types: [{ id: 'cutlass', name: 'Cutlass', scu: 46, drive: 'KNOWN' }],
};

/** Builds a trade. */
export const trade = (side, extra = {}) => ({
    commodityId: 'gold',
    commodityName: 'Gold',
    side,
    scu: 10,
    scuPerShip: [10],
    price: 5,
    offeredScu: 100,
    age: 'FRESH',
    reportedAt: '2026-01-01T00:00:00Z',
    ...extra,
});

/** Builds a stop at a terminal. */
export const stop = (id, trades, extra = {}) => ({
    terminalId: id,
    terminalName: `Terminal ${id}`,
    starSystemName: 'Stanton',
    locationKind: 'CITY',
    violations: [],
    trades,
    overheadSeconds: 600,
    surchargeSeconds: 0,
    loadingSeconds: 60,
    loadingModes: ['AUTO_LOAD'],
    estimates: [],
    ...extra,
});

/** Builds a leg. */
export const leg = (extra = {}) => ({
    seconds: 300,
    metres: 2e9,
    estimates: [],
    points: [],
    sections: [],
    ...extra,
});

/** Builds a route that buys at the first and sells at the last of its stops. */
export function route(stops, extra = {}) {
    return {
        title: 'Terminal a → Terminal b',
        profit: 1000,
        revenue: 1500,
        capital: 500,
        profitPerHour: 4000,
        seconds: 900,
        stops,
        legs: stops.slice(1).map(() => leg()),
        ships: [{ capital: 500, revenue: 1500, profit: 1000, profitPerHour: 4000 }],
        marks: [],
        missingForcedTerminalIds: [],
        ...extra,
    };
}

/** Builds an ended job with a result. */
export const job = (routes, extra = {}) => ({
    id: 'job',
    kind: 'SEARCH',
    status: 'COMPLETED',
    createdAt: '2026-01-01T00:00:00Z',
    deadlineSeconds: 60,
    request: { objective: 'PROFIT_PER_HOUR', maxStops: 3 },
    ships: [{ shipTypeId: 'cutlass', plannedScu: 46 }],
    result: { routes },
    ...extra,
});
