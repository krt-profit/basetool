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

/** The tab "Routen" of a mission (REQ-TRADE-112, REQ-TRADE-113, REQ-TRADE-185). */

import { busyWhile } from '/js/kernel/krt-busy.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { askLast, dropWish, ReadFailure } from '/js/kernel/last-wish.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { answerWithin } from '/js/traderoute/answer-time.js';
import { timers } from '/js/traderoute/browser-flight.js';
import { readOnReturn } from '/js/traderoute/flight-following.js';
import { rateOpenFlight } from '/js/traderoute/flight-layer.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { crewCards, ownChains } from '/js/traderoute/mission-crew-card.js';
import { plainFleet, startingFleet } from '/js/traderoute/mission-fleet-form.js';
import { MissionFlight } from '/js/traderoute/mission-flight.js';
import { closeAddDialog, openAddDialog } from '/js/traderoute/mission-route-add.js';
import { MissionRouteList } from '/js/traderoute/mission-route-list.js';
import { MissionRoutePanel } from '/js/traderoute/mission-route-panel.js';
import { missionView, showComputed } from '/js/traderoute/mission-route-view.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { missionPageUrl, missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import { isEnded } from '/js/traderoute/route-job.js';
import { hearRoutes, MISSION_SECTIONS } from '/js/traderoute/route-live.js';
import { readMissionRoutes, readRouteChoices } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';
import { isShown } from '/js/traderoute/route-work.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteView } from '/js/traderoute/route-view.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */
/** @typedef {ApiDto<'TradeRoute'>} Plan */

/**
 * The section of the mission's room that announces every write to a flight. The list of the routes shows
 * only its start and its end, which `routes` announces as well.
 */
const FLIGHT_SECTION = 'flight';

/** The crew board, whose redraw follows a change of its units on this page. */
const CREW_BOARD = 'crew-board-results';

/** What the wishes of the search belong to. */
const SEARCH = 'search';

/** The wish for the plan of a route. */
const PLAN = 'plan';

/** The wish for the search. */
const ROUTES = 'routes';

/** The wishes that open something in the tab itself, which leaving it does not take back. */
const IN_THE_TAB = [PLAN, ROUTES];

/**
 * Finds a part of the tab.
 *
 * @param {string} name its name
 * @returns {HTMLElement} the part, which the tab's template provides
 */
function tabPart(name) {
    return /** @type {HTMLElement} */ (document.getElementById(`mission-routes-${name}`));
}

/** The tab with its tiles, the opened one and the search for a new route. */
class MissionRoutesTab {
    /**
     * @param {string} missionId the mission
     * @param {string} missionName what it is called
     */
    constructor(missionId, missionName) {
        this.missionId = missionId;
        this.missionName = missionName;
        this.url = missionRoutesUrl(missionId);
        /** @type {MissionRoutes} */
        this.routes = {};
        /** @type {Map<string, Plan>} */
        this.plans = new Map();
        /** @type {Map<string, number | undefined>} */
        this.planVersions = new Map();
        /** The routes whose plan could not be read. */
        this.lostPlans = /** @type {Set<string>} */ (new Set());
        /** The flights the member opened or that show in an opened plan, by their route. */
        this.flights = /** @type {Map<string, MissionFlight>} */ (new Map());
        this.alone = oneAtATime();
        this.list = new MissionRouteList(tabPart('list'), missionId);
        /** Draws the tab, after a press on it ended. */
        this.draw = heldDraw(tabPart('tab'), () => this.render());
        this.panel = /** @type {MissionRoutePanel | null} */ (null);
        this.search = /** @type {{ view: RouteView } | null} */ (null);
        this.choices = /** @type {Promise<RouteChoices> | null} */ (null);
    }

    /**
     * Reads what a route can name, once.
     *
     * @returns {Promise<RouteChoices>} the choices
     * @throws {ReadFailure} when they cannot be read or nobody answers
     */
    async readChoices() {
        this.choices ??= readRouteChoices();
        const choices = await answerWithin(this.choices, null, timers).catch(() => null);
        if (choices !== null) return choices;
        this.choices = null;
        throw new ReadFailure(routeText('mission.failed'));
    }

    /** Takes the opened plan off the tab, which follows its job no more. */
    closePanel() {
        this.panel?.leave();
        this.panel = null;
    }

    /** Reads the mission's routes and draws them in place, and the flights that show, also without them. */
    async refresh() {
        const isNewest = await busyWhile(tabPart('crew'), () => this.readRoutes());
        if (isNewest) await this.readFlights();
    }

    /**
     * Reads the mission's routes and draws them in place.
     *
     * @returns {Promise<boolean>} false when a later read took the place of this one
     */
    async readRoutes() {
        /** @type {MissionRoutes} */
        let routes;
        try {
            routes = await busyWhile(tabPart('list'), () =>
                krtFetch.getJson(this.url, { key: 'mission-routes' }),
            );
        } catch (error) {
            const lost = /** @type {Error} */ (error).name !== 'AbortError';
            tabPart('lost').hidden = !lost;
            return lost;
        }
        tabPart('lost').hidden = true;
        this.take(routes);
        await this.panel?.refresh();
        await this.readPlans();
        return true;
    }

    /** Reads the flights that show or whose writes the page waits for. */
    async readFlights() {
        const showing = [...this.flights.values()].filter(
            ({ follows, routeId }) => follows || routeId === this.panel?.routeId,
        );
        await Promise.all(showing.map((flight) => flight.read()));
    }

    /**
     * Finds the flight of a route.
     *
     * @param {string} routeId the route
     * @returns {MissionFlight} the flight, which reads itself when it shows
     */
    flight(routeId) {
        const known = this.flights.get(routeId);
        if (known) return known;
        const { missionId, missionName } = this;
        const flight = new MissionFlight(routeId, {
            missionId,
            missionName,
            routes: () => this.routes,
            choices: () => this.readChoices(),
            draw: () => {
                this.panel?.draw();
                this.draw();
            },
            onChanged: () => void this.refresh(),
        });
        this.flights.set(routeId, flight);
        return flight;
    }

    /**
     * Takes a state of the mission's routes, unless their order is older than the known one.
     *
     * @param {MissionRoutes} routes the state
     */
    take(routes) {
        if ((routes.routesVersion ?? 0) < (this.routes.routesVersion ?? 0)) return;
        const isEnding = routes.frozen && !this.routes.frozen;
        this.routes = routes;
        const isGone = (/** @type {{ of?: string }} */ { of }) =>
            of !== undefined && of !== SEARCH && !routes.routes?.some(({ id }) => id === of);
        if (this.panel && isGone({ of: this.panel.routeId })) this.closePanel();
        dropWish(isGone);
        if (isEnding) {
            this.closeSearch();
            closeAddDialog();
        }
        this.draw();
    }

    /**
     * Shows a change this page made. The next one can name the new order at once, whatever becomes of
     * the reading that follows.
     *
     * @param {MissionRoutes} [answer] the routes as the write answered with them
     */
    async changed(answer) {
        if (answer) this.take(answer);
        await this.refresh();
    }

    /** Draws the head, the tiles and the crew's cards; the opened plan stays as it is. */
    render() {
        const { routes = [], limit = 0, manageable = false, frozen = false } = this.routes;
        tabPart('count').textContent = String(routes.length);
        tabPart('places').textContent = routeText('mission.places', routes.length, limit);
        tabPart('empty').hidden = routes.length > 0;
        tabPart('frozen').hidden = !frozen;
        for (const name of ['add', 'search']) {
            const button = document.getElementById(`mission-routes-${name}`);
            if (!button) continue;
            button.hidden = !manageable || frozen;
            /** @type {HTMLButtonElement} */ (button).disabled = routes.length >= limit;
        }
        const carded = new Set(this.crewedRoutes());
        this.list.draw(
            routes,
            manageable,
            this.panel,
            (id) => this.flights.get(id)?.noticeAt(undefined, !carded.has(id)) ?? null,
        );
        this.renderCrew();
    }

    /** Draws the cards of the member's own units. */
    renderCrew() {
        patchHtml(
            tabPart('crew'),
            krtHtml`${crewCards(this.routes, this.plans, this.lostPlans, (routeId, unitId) => this.flights.get(routeId)?.noticeAt(unitId) ?? null)}`,
        );
    }

    /** @returns {string[]} the routes the member's own units fly, which their cards name */
    crewedRoutes() {
        return ownChains(this.routes).flatMap(({ links = [] }) =>
            links.map(({ routeId = '' }) => routeId),
        );
    }

    /** Reads the plans the member's own units fly and draws their cards with them. */
    async readPlans() {
        const flown = new Set(this.crewedRoutes());
        const outdated = (this.routes.routes ?? []).filter(
            ({ id = '', contentVersion }) =>
                flown.has(id) && this.planVersions.get(id) !== contentVersion,
        );
        if (outdated.length === 0) return;
        await Promise.all(outdated.map(({ id = '' }) => this.readPlan(id)));
        this.draw();
    }

    /**
     * Reads the plan of one route, or notes that it could not be read.
     *
     * @param {string} id the route
     */
    async readPlan(id) {
        const { missionId } = this;
        try {
            const { plan, summary } = await krtFetch.getJson(
                storedRouteUrl('mission', { id, missionId }),
            );
            this.plans.set(id, plan);
            this.planVersions.set(id, summary.contentVersion);
            this.lostPlans.delete(id);
        } catch (_ignored) {
            this.lostPlans.add(id);
        }
    }

    /**
     * Opens the plan of a route, or closes the opened one.
     *
     * @param {string} routeId the route
     */
    async toggle(routeId) {
        const closing = this.panel?.routeId === routeId;
        this.closePanel();
        this.closeSearch();
        if (!closing) {
            const choices = await askLast({ what: PLAN, of: routeId }, () => this.readChoices());
            if (!choices) return;
            this.panel = new MissionRoutePanel(routeId, {
                missionId: this.missionId,
                choices,
                routes: () => this.routes,
                flight: this.flight(routeId),
                onChanged: (answer) => this.changed(answer),
            });
        }
        this.draw();
        await this.panel?.open();
    }

    /**
     * Moves a route by one place.
     *
     * @param {string} routeId the route
     * @param {string | undefined} way `up` or `down`
     */
    async move(routeId, way) {
        const { routes = [], routesVersion } = this.routes;
        const routeIds = routes.map(({ id }) => id);
        const from = routeIds.indexOf(routeId);
        const to = way === 'up' ? from - 1 : from + 1;
        [routeIds[from], routeIds[to]] = [routeIds[to], routeIds[from]];
        const { ok, body } = await routeFetch.write({
            method: 'PUT',
            url: `${this.url}/order`,
            payload: { routesVersion, routeIds },
            toast: false,
            errorMessage: routeText('mission.failed'),
            submitter: false,
            reread: async () => {
                const today = await readMissionRoutes(this.missionId);
                const order = today.routes?.map(({ id }) => id) ?? [];
                return order.join() === routeIds.join() ? today : null;
            },
        });
        await this.changed(ok ? body : undefined);
    }

    /** Searches routes for every unit that can join, to add one of them. */
    async searchFleet() {
        const units = this.routes.units ?? [];
        const fleet = plainFleet(units, startingFleet(units, null));
        if (fleet.length === 0) {
            showFrontendErrorToast(routeText('mission.fleet.none'));
            return;
        }
        const choices = await askLast({ what: ROUTES, of: SEARCH }, () => this.readChoices());
        if (!choices) return;
        if (this.panel) await this.toggle(this.panel.routeId);
        if (this.routes.frozen) return;
        tabPart('found').hidden = false;
        const flying = fleet.map(({ unitId }) => /** @type {string} */ (unitId));
        this.search = {
            view:
                this.search?.view ??
                missionView(tabPart('status'), tabPart('result'), choices, {
                    pageAddress: () => missionPageUrl({ missionId: this.missionId }),
                    buttons: ({ job }) => [
                        {
                            id: 'adopt',
                            key: 'mission.action.adoptSearch',
                            kind: 'btn--cta',
                            disabled: !job || !isEnded(job),
                        },
                    ],
                    onAction: () => void this.addFound(),
                    fleet: () =>
                        (this.search?.view.work.search?.units ?? []).map((unitId) => {
                            const unit = this.routes.units?.find(({ id }) => id === unitId);
                            return { name: unit?.name ?? '', own: unit?.aboard === true };
                        }),
                }),
        };
        await showComputed(
            this.search.view,
            `${this.url}/search`,
            { fleet, routeId: null },
            { search: { units: flying } },
        );
    }

    /**
     * Asks for a name and adds the found route to the mission. An expired search runs again first. The
     * search leaves the page with its route, unless another one shows by then.
     */
    async addFound() {
        const { search } = this;
        if (!search) return;
        const { view } = search;
        const fleet = view.work.search?.units ?? [];
        const storable = await view.storable({ what: 'adopt', of: SEARCH });
        if (!storable || storable.renewed || this.routes.frozen) return;
        openAddDialog(
            this.missionId,
            this.routes,
            { route: storable.route, content: storable.content, fleet, title: storable.title },
            (stored) => {
                if (this.search === search && isShown(view.work, storable.route)) {
                    this.closeSearch();
                }
                void this.changed(stored);
            },
        );
    }

    /** Takes the search and its result off the page, and with them what waits for its route. */
    closeSearch() {
        dropWish(({ of }) => of === SEARCH);
        this.search?.view.forget();
        tabPart('result').replaceChildren();
        tabPart('found').hidden = true;
    }

    /** Hears the buttons of the tab and the signals of the mission and of the member's jobs. */
    bind() {
        tabPart('list').addEventListener('click', (event) => {
            const button = /** @type {HTMLElement} */ (event.target).closest('button');
            const { missionRoute } =
                /** @type {HTMLElement | null | undefined} */ (
                    button?.closest('[data-mission-route]')
                )?.dataset ?? {};
            if (!button || !missionRoute) return;
            if (button.hasAttribute('data-mission-open')) void this.toggle(missionRoute);
            const { missionMove } = button.dataset;
            if (missionMove) void this.alone(() => this.move(missionRoute, missionMove));
        });
        tabPart('crew').addEventListener('click', (event) => {
            const button = /** @type {HTMLElement} */ (event.target).closest('button');
            if (button?.hasAttribute('data-mission-crew-retry')) {
                void busyWhile(tabPart('crew'), () => this.readPlans());
            }
            const { missionFlight, missionFlown } = button?.dataset ?? {};
            const card = /** @type {HTMLElement | null | undefined} */ (
                button?.closest('[data-mission-crew]')
            );
            if (missionFlight && missionFlown) {
                void this.flight(missionFlown).act(missionFlight, card?.dataset.missionCrew);
            }
        });
        tabPart('retry').addEventListener('click', () => void this.refresh());
        document
            .getElementById('mission-routes-add')
            ?.addEventListener('click', () =>
                openAddDialog(
                    this.missionId,
                    this.routes,
                    null,
                    (stored) => void this.changed(stored),
                ),
            );
        document
            .getElementById('mission-routes-search')
            ?.addEventListener('click', () => void this.searchFleet());
        const refresh = () => void this.refresh();
        document.addEventListener('krt:mission-changed', (event) => {
            const { sections } = /** @type {CustomEvent<{ sections: string[] }>} */ (event).detail;
            const heard = sections.filter((section) => MISSION_SECTIONS.includes(section));
            if (heard.some((section) => section !== FLIGHT_SECTION)) refresh();
            else if (heard.length > 0) void this.readFlights();
        });
        readOnReturn(() => void this.readFlights());
        document.addEventListener('krt:mission-resync', refresh);
        const pane = /** @type {HTMLElement} */ (document.getElementById('pane-routes'));
        new MutationObserver(() => {
            if (!pane.classList.contains('on')) dropWish(({ what }) => !IN_THE_TAB.includes(what));
        }).observe(pane, { attributeFilter: ['class'] });
        document.addEventListener('krt:swapped', (event) => {
            const { container } = /** @type {CustomEvent<{ container?: HTMLElement }>} */ (event)
                .detail;
            if (container?.id === CREW_BOARD) refresh();
        });
        const signalled = () => {
            this.panel?.view.jobs.signalled();
            this.search?.view.jobs.signalled();
        };
        const rate = () => {
            this.panel?.ratings.refresh();
            this.panel?.view.ratings.refresh();
            this.search?.view.ratings.refresh();
            rateOpenFlight();
        };
        hearRoutes(tabPart('tab').dataset.liveSyncTopic, {
            onOwn: (sections) => {
                if (sections.includes('jobs')) signalled();
                if (sections.includes('reports')) rate();
            },
            onResync: () => {
                signalled();
                rate();
            },
            onData: () => {
                refresh();
                rateOpenFlight();
            },
        });
    }
}

const { missionId = '', missionName = '' } = tabPart('tab').dataset;
const tab = new MissionRoutesTab(missionId, missionName);
tab.bind();
void tab.refresh();
