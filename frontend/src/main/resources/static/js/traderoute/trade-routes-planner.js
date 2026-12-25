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

/** The planner page: it opens the working state of the tab and wires the page's parts together. */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { readRouteAvoidances, storeRouteAvoidances } from '/js/kernel/krt-route-avoidances.js';
import { openCodeDialog, openSaveDialog, openShareDialog } from '/js/traderoute/route-dialogs.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { RoutePlanner } from '/js/traderoute/route-planner.js';
import { countSavedRoutes, readDrives, readRouteChoices } from '/js/traderoute/route-reads.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { openStopTimes } from '/js/traderoute/route-stop-times.js';
import { readForm, readWork, storeForm, storeWork, workOf } from '/js/traderoute/route-work.js';

/** @import { RouteView } from '/js/traderoute/route-view.js' */
/** @import { RouteWork } from '/js/traderoute/route-work.js' */

/** From this width on the request stands beside the result and never collapses. */
const TWO_COLUMNS = '(min-width: 1025px)';

/** What the address of the page ends in to start with the ships. */
const SHIPS = '#ships';

const tabStorage = () => window.sessionStorage;
const browserStorage = () => window.localStorage;

/**
 * Finds a part of the page.
 *
 * @param {string} id its id
 * @returns {HTMLElement} the part, which the page's template provides
 */
function part(id) {
    return /** @type {HTMLElement} */ (document.getElementById(id));
}

/** @returns {RouteWork} the tab's working state, or a new one with the form's last values */
function startingWork() {
    const work = readWork(tabStorage);
    if (work) return work;
    const draft = readForm(browserStorage);
    draft.avoided = readRouteAvoidances(browserStorage);
    return workOf(draft);
}

/** Shows how many routes the member keeps. */
async function showSavedCount() {
    const count = part('route-saved-count');
    try {
        count.textContent = String(await countSavedRoutes());
        count.hidden = false;
    } catch (_ignored) {
        count.hidden = true;
    }
}

/**
 * Lets the request box open and close on narrow pages.
 *
 * @param {boolean} collapsed whether it starts closed
 * @returns {() => void} closes it on a narrow page
 */
function bindRequestBox(collapsed) {
    const box = part('route-request');
    const wide = window.matchMedia(TWO_COLUMNS);
    const show = (/** @type {boolean} */ open) => {
        box.toggleAttribute('data-collapsed', !open);
        for (const button of box.querySelectorAll('[data-route-box]')) {
            button.setAttribute('aria-expanded', String(open));
        }
    };
    box.addEventListener('click', (event) => {
        const button = /** @type {Element} */ (event.target).closest('[data-route-box]');
        if (button) show(button.getAttribute('data-route-box') === 'open');
    });
    wide.addEventListener('change', () => {
        if (wide.matches) show(true);
    });
    show(wide.matches || !collapsed);
    return () => {
        if (!wide.matches) show(false);
    };
}

/**
 * Asks how many routes the member keeps and opens the dialog that saves the shown one.
 *
 * @param {RouteView} view the result
 */
async function save(view) {
    const route = view.shownRoute();
    const saved = await countSavedRoutes();
    openSaveDialog(
        route,
        view.routes()[route.routeIndex].title ?? '',
        { saved, limit: view.choices.limits.savedRoutes },
        () => {
            view.markSaved(route.routeIndex);
            showSavedCount();
        },
    );
}

/**
 * Opens the dialog that shares the shown route.
 *
 * @param {RouteView} view the result
 */
function share(view) {
    const source = view.shownRoute();
    openShareDialog(
        { source },
        view.work.source?.name ?? view.routes()[source.routeIndex].title ?? '',
    );
}

/** Reads the choices and starts the planner, or offers to try again. */
async function start() {
    const page = part('route-planner');
    const loading = part('route-loading');
    const lost = part('route-lost');
    loading.hidden = false;
    lost.hidden = true;
    /** @type {Awaited<ReturnType<typeof readRouteChoices>>} */
    let choices;
    try {
        choices = await readRouteChoices();
    } catch (_ignored) {
        loading.hidden = true;
        lost.hidden = false;
        return;
    }
    loading.hidden = true;
    const result = part('route-result');
    const { savedRoute, liveSyncTopic } = page.dataset;
    const work = startingWork();
    const opening = savedRoute && work.source?.id !== savedRoute;
    const collapse = bindRequestBox(
        window.location.hash !== SHIPS && (Boolean(savedRoute) || work.job !== null),
    );
    const planner = new RoutePlanner(
        {
            form: part('route-request'),
            source: part('route-source'),
            status: part('route-status'),
            news: part('route-news'),
            result,
        },
        choices,
        work,
        {
            fetch: krtFetch,
            readDrives,
            keepForm: (draft) => {
                storeForm(browserStorage, draft);
                storeRouteAvoidances(browserStorage, draft.avoided);
            },
            keepWork: (kept) => storeWork(tabStorage, kept),
            save,
            share,
            follow: bindStopIndex(result),
        },
    );
    part('route-content').hidden = false;
    part('route-search').addEventListener('click', () => {
        collapse();
        planner.search();
    });
    part('route-reset').addEventListener('click', () => planner.reset());
    part('route-times').addEventListener('click', () => openStopTimes());
    hearRoutes(liveSyncTopic, {
        onOwn: (sections) => {
            if (sections.includes('jobs')) planner.view.jobs.signalled();
            if (sections.includes('saved')) showSavedCount();
        },
        onResync: () => {
            planner.view.jobs.signalled();
            showSavedCount();
        },
        onData: () => planner.view.showNews(),
    });
    if (window.location.hash === SHIPS) planner.form.openGroup('ships');
    if (opening) {
        planner.open(`/api/proxy/trade-routes/saved/${savedRoute}/open`, undefined, (body) => ({
            job: body.job,
            source: {
                kind: 'saved',
                id: body.route.id,
                name: body.route.name,
                note: body.route.note,
                code: null,
            },
        }));
    }
}

part('route-code').addEventListener('click', openCodeDialog);
part('route-lost-retry').addEventListener('click', start);
showSavedCount();
start();
