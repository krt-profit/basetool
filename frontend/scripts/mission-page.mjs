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

/** Opens the tab of a mission's routes for the node tests. */

import { job, route, stop, trade } from './route-harness.mjs';
import { openPage, READS, settle } from './route-page.mjs';

/** The address of the mission's routes. */
export const ROUTES = '/api/proxy/missions/m/trade-routes';

/** The address of its first route. */
export const ONE = `${ROUTES}/m1`;

/** The address of a job. */
export const JOB = '/api/proxy/trade-routes/jobs/job';

/** The stored plan. */
export const PLAN = route([stop('a', [trade('PURCHASE')]), stop('b', [trade('SALE')])]);

/** Builds a unit of the mission. */
export const unit = (id, extra = {}) => ({
    id,
    name: id,
    shipTypeId: 'hull',
    shipTypeName: 'Hull',
    ...extra,
});

/** Builds a mission route in the list. */
export const summary = (contentVersion, id = 'm1', reservedScu = 0) => ({
    id,
    name: 'Gold run',
    title: 'a → b',
    contentVersion,
    fleetSelected: true,
    ships: [{ unitId: 'alpha', unitName: 'alpha', reservedScu, aboard: false, changes: [] }],
});

/** Opens the tab on a mission whose stored state the test may change. */
export async function tab({ answers: own = {}, state = {}, missionId = 'm', slow = {} } = {}) {
    const mission = {
        routesVersion: 1,
        limit: 10,
        manageable: true,
        units: [unit('alpha'), unit('beta')],
        chains: [],
        routes: [summary(3)],
        ...state,
    };
    const answers = {
        ...READS,
        [`GET ${ROUTES}`]: () => ({ body: mission }),
        [`GET ${ONE}`]: () => ({ body: { summary: mission.routes[0], plan: PLAN } }),
        [`POST ${ONE}/open`]: () => ({ body: job([PLAN]) }),
        [`POST ${ONE}/plan`]: () => ({ body: job([PLAN]) }),
        [`GET ${JOB}`]: () => ({ body: job([PLAN]) }),
        [`PUT ${ONE}/content`]: ({ contentVersion }) => {
            mission.routes = [summary(contentVersion + 1), ...mission.routes.slice(1)];
            return { body: { summary: mission.routes[0], plan: PLAN } };
        },
        [`PUT ${ROUTES}/order`]: ({ routesVersion, routeIds }) => {
            if (routesVersion !== mission.routesVersion) return { status: 409 };
            mission.routesVersion += 1;
            mission.routes = routeIds.map((id) =>
                mission.routes.find((stored) => stored.id === id),
            );
            return { body: mission };
        },
        ...own,
    };
    const page = await openPage({
        templates: [
            'fragments/mission-routes',
            'fragments/route-dialogs',
            'fragments/rating-dialog',
            'fragments/flight-layer',
            'fragments/flight-entry',
        ],
        entry: 'mission-routes',
        root: 'mission-routes-tab',
        around: '<span id="mission-routes-count"></span>',
        data: { missionId, missionName: 'Frachtlauf', liveSyncTopic: 'own' },
        answers,
        slow,
    });
    const signal = async (next) => {
        Object.assign(mission, next);
        page.did.topics['traderoutes-data'].onChanged();
        await settle();
    };
    /** Changes the mission's state and tells the page as the mission's room does. */
    const told = async (next) => {
        Object.assign(mission, next);
        page.document.dispatchEvent({
            type: 'krt:mission-changed',
            detail: { sections: ['routes'] },
        });
        await settle();
    };
    const submitFleet = async () => {
        const form = page.document.querySelector('[data-panel-fleet]');
        form.fire('submit', { submitter: form.querySelector('[type="submit"]') });
        await settle();
    };
    const field = (name) => page.document.querySelector(`[data-fleet-field="${name}"]`);
    const type = (name, value) => {
        field(name).focus();
        field(name).value = value;
        field(name).fire('input');
    };
    const hinted = () => !page.document.querySelector('[data-fleet-outdated]').hidden;
    return { page, answers, mission, signal, told, submitFleet, field, type, hinted };
}
