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
import { askLast, dropWish, tellFailure } from '/js/kernel/last-wish.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { FLIGHT_SECTION, memberFlight } from '/js/traderoute/member-flight.js';
import { openingChoices, readPlannerChoices } from '/js/traderoute/planner-choices.js';
import { rateFlight, showPlannerFlight } from '/js/traderoute/planner-flight-loader.js';
import { loadResults } from '/js/traderoute/planner-results-loader.js';
import { FLIGHT_HASH, forgetFlight } from '/js/traderoute/route-address.js';
import { openCodeDialog } from '/js/traderoute/route-code.js';
import { RouteForm } from '/js/traderoute/route-form.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { readSavedRoutes, readDrives } from '/js/traderoute/route-reads.js';
import { freshDraft } from '/js/traderoute/route-request.js';
import { openStopTimes } from '/js/traderoute/route-stop-times.js';
import { routeText } from '/js/traderoute/route-text.js';
import { readForm, readTab, storeForm, storeWork, workOf } from '/js/traderoute/route-work.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RoutePlanner } from '/js/traderoute/route-planner.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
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
 * Opens the last form values for a tab without saved work.
 *
 * @returns {RouteWork} a new working state
 */
function startingWork() {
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

/** Takes the opened route out of the address, so a reload shows the working state of the tab. */
function forgetOpened() {
    const { pathname, hash } = window.location;
    window.history.replaceState(window.history.state, '', pathname + hash);
}

/**
 * Keeps saved counts and the flight bar current before any results mount.
 *
 * @param {string | undefined} liveSyncTopic the member's room
 * @param {() => RoutePlanner | undefined} active the mounted planner, if any
 */
function follow(liveSyncTopic, active) {
    const rate = () => {
        void active()?.view.ratings.refresh();
        rateFlight();
    };
    hearRoutes(liveSyncTopic, {
        onOwn: (sections) => {
            if (sections.includes('jobs')) active()?.signalled();
            if (sections.includes('reports')) rate();
            if (sections.includes('saved')) showSavedCount();
            if (sections.includes(FLIGHT_SECTION)) void memberFlight.read();
        },
        onResync: () => {
            active()?.signalled();
            rate();
            showSavedCount();
            void memberFlight.read();
        },
        onData: () => {
            active()?.view.showNews();
            rateFlight();
        },
    });
}

/**
 * Keeps one form and attaches the editor to it once the tab has a result to work with.
 *
 * @param {RouteChoices} choices the choices
 * @param {RouteWork} work the state of this tab
 * @param {Awaited<ReturnType<typeof loadResults>> | null} restored the controls for an existing route
 */
function startForm(choices, work, restored) {
    const { savedRoute, flownFlight, liveSyncTopic } = part('route-planner').dataset;
    const requestBox = bindRequestBox(
        window.location.hash !== SHIPS && (Boolean(savedRoute || flownFlight) || work.job !== null),
    );
    /** @type {RoutePlanner | undefined} */
    let planner;
    const takeDraft = (/** @type {RouteDraft} */ draft) => {
        work.draft = draft;
        if (work.source === null) {
            storeForm(browserStorage, draft);
            storeRouteAvoidances(browserStorage, draft.avoided);
        }
        storeWork(tabStorage, work);
        planner?.renderChanged();
    };
    const form = new RouteForm(part('route-request'), choices, work.draft, {
        readDrives,
        openingRoute: Boolean(savedRoute || flownFlight),
        onChange: (draft, cause) => {
            if (!planner) {
                const cancelled = dropWish(
                    ({ what, of }) => what === 'planner' && of !== 'continue',
                );
                if (cancelled && cause === 'drive') {
                    showFrontendErrorToast(routeText('drive.changed'));
                }
            }
            takeDraft(draft);
        },
        reveal: requestBox.open,
    });

    /**
     * @param {Awaited<ReturnType<typeof loadResults>>} controls the loaded editor
     * @returns {RoutePlanner} the editor attached to this form
     */
    function attach(controls) {
        planner ??= controls.mountResults(form, choices, work, {
            part,
            takeDraft,
            storage: tabStorage,
            keepWork: (kept) => storeWork(tabStorage, kept),
            showSavedCount,
            openFlight,
        });
        return planner;
    }

    /**
     * @param {'search' | 'build' | 'continue'} action the action that needs the editor
     * @param {(loaded: RoutePlanner) => Promise<boolean>} run starts the request
     * @returns {Promise<boolean>} whether the request started
     */
    async function begin(action, run) {
        let active = planner;
        if (!active) {
            const controls = await askLast({ what: 'planner', of: action }, () =>
                busyWhile(part('route-result'), loadResults),
            );
            if (!controls) return false;
            active = attach(controls);
        }
        const begun = await run(active);
        if (begun) requestBox.close();
        return begun;
    }

    /** @returns {Promise<void>} settles once the flight opens or cannot be opened */
    function openFlight() {
        return showPlannerFlight(choices, (request, terminalId) =>
            begin('continue', (loaded) => loaded.buildOn(request, terminalId)),
        );
    }

    if (restored) attach(restored);
    part('route-content').hidden = false;
    part('route-search').addEventListener('click', () =>
        begin('search', (loaded) => loaded.search()),
    );
    part('route-build').addEventListener('click', () => begin('build', (loaded) => loaded.build()));
    part('route-reset').addEventListener('click', () => {
        dropWish();
        const draft = freshDraft();
        form.show(draft);
        takeDraft(draft);
    });
    part('route-times').addEventListener('click', () => openStopTimes());
    follow(liveSyncTopic, () => planner);
    if (window.location.hash === SHIPS) form.openGroup('ships');
    const openAsked = () => {
        if (window.location.hash === FLIGHT_HASH) void openFlight();
        else dropWish();
    };
    window.addEventListener('hashchange', openAsked);
    openAsked();
    if (savedRoute) planner?.openStored('saved', savedRoute, forgetOpened);
    else if (flownFlight) planner?.openFlown(flownFlight, forgetOpened);
}

/**
 * Loads the result controls before binding the page if it has work to resume.
 *
 * @param {typeof readPlannerChoices} read the opening request or a fresh pair of reads
 * @returns {Promise<(() => void) | null>} mounts the prepared form when the loading state ends
 */
async function prepare(read) {
    const choices = await read();
    if (!choices) return null;
    const tab = readTab(tabStorage);
    const { savedRoute, flownFlight } = part('route-planner').dataset;
    const resume =
        savedRoute ||
        flownFlight ||
        tab?.work.job ||
        tab?.work.built ||
        tab?.work.source ||
        (tab && Object.keys(tab.edits).length > 0);
    const restored = resume ? await loadResults().catch(tellFailure) : null;
    if (resume && !restored) return null;
    const work =
        tab && restored
            ? restored.resumeWork(tab, choices.limits.historySteps)
            : (tab?.work ?? startingWork());
    return () => startForm(choices, work, restored);
}

/**
 * Starts the planner or offers to try again.
 *
 * @param {typeof readPlannerChoices} read the opening request or a fresh pair of reads
 */
async function start(read) {
    const loading = part('route-loading');
    const lost = part('route-lost');
    loading.hidden = false;
    lost.hidden = true;
    const mount = await busyWhile(part('route-result'), () => prepare(read));
    loading.hidden = true;
    lost.hidden = Boolean(mount);
    mount?.();
}

part('route-code').addEventListener('click', () => {
    if (part('route-content').hidden) forgetFlight();
    openCodeDialog();
});
part('route-lost-retry').addEventListener('click', () => start(readPlannerChoices));
showSavedCount();
start(() => openingChoices);
