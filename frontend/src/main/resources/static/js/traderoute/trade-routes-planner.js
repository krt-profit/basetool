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

import { busyWhile } from '/js/kernel/krt-busy.js';
import { readRouteAvoidances, storeRouteAvoidances } from '/js/kernel/krt-route-avoidances.js';
import { dropWish } from '/js/kernel/last-wish.js';
import { showKrtConfirm } from '/js/kernel/toast.js';
import { rateOpenFlight } from '/js/traderoute/flight-layer.js';
import { continueFlight } from '/js/traderoute/flight-opening.js';
import { fly } from '/js/traderoute/flight-start.js';
import { flightMapUrl } from '/js/traderoute/map-route-address.js';
import { FLIGHT_SECTION, memberFlight } from '/js/traderoute/member-flight.js';
import { openingChoices, readPlannerChoices } from '/js/traderoute/planner-choices.js';
import { FLIGHT_HASH } from '/js/traderoute/route-address.js';
import { askAboutConflict } from '/js/traderoute/route-conflict-dialog.js';
import { editDialogs } from '/js/traderoute/route-edit-dialogs.js';
import {
    openCodeDialog,
    openMissionDialog,
    openSaveDialog,
    openShareDialog,
    openUnitDialog,
    readUnits,
} from '/js/traderoute/route-dialogs.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { RoutePlanner } from '/js/traderoute/route-planner.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { readSavedRoutes, readDrives, readRatings } from '/js/traderoute/route-reads.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { openStopTimes } from '/js/traderoute/route-stop-times.js';
import { readForm, readWork, storeForm, storeWork, workOf } from '/js/traderoute/route-work.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RouteEditor } from '/js/traderoute/route-editor.js' */
/** @import { Beside } from '/js/traderoute/route-beside.js' */
/** @import { AddedToMission, AddedToUnit, SavedAs } from '/js/traderoute/route-planner.js' */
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

/**
 * Opens the working state.
 *
 * @param {number} historySteps the most edit steps of a route
 * @returns {RouteWork} the tab's working state, or a new one with the form's last values
 */
function startingWork(historySteps) {
    const work = readWork(tabStorage, historySteps);
    if (work) return work;
    const draft = readForm(browserStorage);
    draft.avoided = readRouteAvoidances(browserStorage);
    return workOf(draft);
}

/** Shows how many routes the member keeps. */
async function showSavedCount() {
    const count = part('route-saved-count');
    try {
        count.textContent = String((await readSavedRoutes()).length);
        count.hidden = false;
    } catch (_ignored) {
        count.hidden = true;
    }
}

/**
 * Lets the request box open and close on narrow pages. What a wide page would have closed is closed
 * once the page gets narrow, unless the member works in it again.
 *
 * @param {boolean} collapsed whether it starts closed
 * @returns {{ open: () => void, close: () => void }} opens it, and closes it as long as
 *     the page is narrow
 */
function bindRequestBox(collapsed) {
    const box = part('route-request');
    const wide = window.matchMedia(TWO_COLUMNS);
    /** Whether the box is closed as long as the page is narrow. */
    let isClosed = collapsed;
    const show = (/** @type {boolean} */ open) => {
        box.toggleAttribute('data-collapsed', !open);
        for (const button of box.querySelectorAll('[data-route-box]')) {
            button.setAttribute('aria-expanded', String(open));
        }
    };
    box.addEventListener('click', (event) => {
        const button = /** @type {Element} */ (event.target).closest('[data-route-box]');
        if (!button) return;
        isClosed = button.getAttribute('data-route-box') !== 'open';
        show(!isClosed);
    });
    for (const type of ['input', 'focusin']) {
        box.addEventListener(type, () => {
            if (wide.matches) isClosed = false;
        });
    }
    const follow = () => {
        const isOpen = wide.matches || !isClosed;
        const focused = box.contains(document.activeElement);
        show(isOpen);
        if (focused && !isOpen) {
            /** @type {HTMLElement} */ (box.querySelector('[data-route-box="open"]')).focus();
        }
    };
    wide.addEventListener('change', follow);
    follow();
    return {
        open: () => {
            isClosed = false;
            follow();
        },
        close: () => {
            isClosed = true;
            follow();
        },
    };
}

/**
 * Opens the dialog that saves the shown route.
 *
 * @param {RouteView} view the result
 * @param {SavedAs} onSaved hears of the saved route
 */
async function save(view, onSaved) {
    const storable = await view.storable({ what: 'save' });
    if (!storable) return;
    openSaveDialog(storable, storable.title, view.choices.limits.savedRoutes, (stored) => {
        onSaved(stored, storable.route);
        showSavedCount();
    });
}

/**
 * Opens the dialog that shares the shown route.
 *
 * @param {RouteView} view the result
 */
async function share(view) {
    const storable = await view.storable({ what: 'share' });
    if (!storable) return;
    const { route, content, title, source } = storable;
    openShareDialog({ source: route }, source?.name ?? title, content);
}

/**
 * Opens the dialog that adds the shown route to a unit.
 *
 * @param {RouteView} view the result
 * @param {AddedToUnit} onAdded hears of the unit route
 */
async function toUnit(view, onAdded) {
    const storable = await view.storable({ what: 'unit' }, readUnits);
    if (!storable) return;
    const { source, title } = storable;
    const choice = { targets: storable.more, unitId: source?.unitId };
    openUnitDialog(storable, source?.name ?? title, choice, (added) =>
        onAdded(added, storable.route),
    );
}

/**
 * Opens the dialog that adds the shown route to the mission it came from.
 *
 * @param {RouteView} view the result
 * @param {Extract<Beside, { kind: 'mission' }>} beside the mission's list
 * @param {AddedToMission} onAdded hears of the mission route
 */
async function toMission(view, beside, onAdded) {
    const storable = await view.storable({ what: 'mission' });
    if (!storable) return;
    openMissionDialog(storable, storable.source?.name ?? storable.title, beside, (added) =>
        onAdded(added, storable.route),
    );
}

/** Takes the opened route out of the address, so a reload shows the working state of the tab. */
function forgetOpened() {
    const { pathname, hash } = window.location;
    window.history.replaceState(window.history.state, '', pathname + hash);
}

/**
 * Starts the planner or offers to try again.
 *
 * @param {typeof readPlannerChoices} read the opening request or a fresh pair of reads
 */
async function start(read) {
    const page = part('route-planner');
    const loading = part('route-loading');
    const lost = part('route-lost');
    loading.hidden = false;
    lost.hidden = true;
    const result = part('route-result');
    const choices = await busyWhile(result, read);
    loading.hidden = true;
    if (!choices) {
        lost.hidden = false;
        return;
    }
    const { savedRoute, flownFlight, liveSyncTopic } = page.dataset;
    const work = startingWork(choices.limits.historySteps);
    const requestBox = bindRequestBox(
        window.location.hash !== SHIPS && (Boolean(savedRoute || flownFlight) || work.job !== null),
    );
    const planner = new RoutePlanner(
        {
            form: part('route-request'),
            source: part('route-source'),
            status: part('route-status'),
            news: part('route-news'),
            changed: part('route-changed'),
            begin: part('route-begin'),
            result,
        },
        choices,
        work,
        {
            fetch: routeFetch,
            readDrives,
            openingRoute: Boolean(savedRoute || flownFlight),
            openRequest: requestBox.open,
            keepForm: (draft) => {
                storeForm(browserStorage, draft);
                storeRouteAvoidances(browserStorage, draft.avoided);
            },
            keepWork: (kept) => storeWork(tabStorage, kept),
            storage: tabStorage,
            confirm: showKrtConfirm,
            ...editDialogs,
            save,
            conflicted: askAboutConflict,
            share,
            toUnit,
            fly: (view) => fly(view, () => openFlight()),
            toMission,
            follow: bindStopIndex(result),
            ratings: { read: readRatings, report: openReportDialog },
        },
    );
    const openFlight = () =>
        continueFlight(() => ({
            choices,
            buildOn: async (request, terminalId) => {
                const built = await planner.buildOn(request, terminalId);
                if (built) requestBox.close();
                return built;
            },
            onMap: flightMapUrl,
        }));
    part('route-content').hidden = false;
    part('route-search').addEventListener('click', async () => {
        if (await planner.search()) requestBox.close();
    });
    part('route-build').addEventListener('click', async () => {
        if (await planner.build()) requestBox.close();
    });
    part('route-reset').addEventListener('click', () => planner.reset());
    part('route-times').addEventListener('click', () => openStopTimes());
    const rate = () => {
        void planner.view.ratings.refresh();
        rateOpenFlight();
    };
    hearRoutes(liveSyncTopic, {
        onOwn: (sections) => {
            if (sections.includes('jobs')) planner.signalled();
            if (sections.includes('reports')) rate();
            if (sections.includes('saved')) showSavedCount();
            if (sections.includes(FLIGHT_SECTION)) void memberFlight.read();
        },
        onResync: () => {
            planner.signalled();
            rate();
            showSavedCount();
            void memberFlight.read();
        },
        onData: () => {
            planner.view.showNews();
            rateOpenFlight();
        },
    });
    if (window.location.hash === SHIPS) planner.form.openGroup('ships');
    const openAsked = () => {
        if (window.location.hash === FLIGHT_HASH) void openFlight();
        else dropWish();
    };
    window.addEventListener('hashchange', openAsked);
    openAsked();
    if (savedRoute) planner.openStored('saved', savedRoute, forgetOpened);
    else if (flownFlight) planner.openFlown(flownFlight, forgetOpened);
}

part('route-code').addEventListener('click', openCodeDialog);
part('route-lost-retry').addEventListener('click', () => start(readPlannerChoices));
showSavedCount();
start(() => openingChoices);
