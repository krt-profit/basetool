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

/** The opened tile of a mission route: plan, recomputation, fleet and actions (REQ-TRADE-112). */

import { busyWhile } from '/js/kernel/krt-busy.js';
import { isConflict } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { revealTab } from '/js/kernel/krt-tab-strips.js';
import { askLast, dropWish, tellFailure } from '/js/kernel/last-wish.js';
import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { beginAsk } from '/js/traderoute/latest-ratings.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { mapUrl } from '/js/traderoute/map-route-address.js';
import { CREW, flightActions, flightButton } from '/js/traderoute/mission-flight-part.js';
import { unitsOf } from '/js/traderoute/mission-plan.js';
import { MissionRouteForm } from '/js/traderoute/mission-route-form.js';
import { computeRoute } from '/js/traderoute/mission-route-jobs.js';
import { plannedShips } from '/js/traderoute/mission-route-tile.js';
import { missionView, showComputed } from '/js/traderoute/mission-route-view.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { sayOnPage } from '/js/traderoute/page-notice.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { missionRoutesUrl, PLANNER_PAGE, storedRouteUrl } from '/js/traderoute/route-address.js';
import { contentOf } from '/js/traderoute/route-content.js';
import {
    openRenameDialog,
    openSaveDialog,
    openShareDialog,
    openUnitDialog,
    readUnits,
} from '/js/traderoute/route-dialogs.js';
import { RouteMaps } from '/js/traderoute/route-maps.js';
import { replacedRoute } from '/js/traderoute/route-outcomes.js';
import { showPlaceSymbols } from '/js/traderoute/route-place-symbols.js';
import { RouteRatings } from '/js/traderoute/route-ratings.js';
import { readDrives, readMissionRoutes, readRatings } from '/js/traderoute/route-reads.js';
import { draftOf } from '/js/traderoute/route-request.js';
import { routeCard } from '/js/traderoute/route-result.js';
import { missionSource } from '/js/traderoute/route-source.js';
import { refusalText } from '/js/traderoute/route-status.js';
import { bindStopIndex, stopIndex } from '/js/traderoute/route-stop-index.js';
import { routeText } from '/js/traderoute/route-text.js';
import { stateOf, storeWork, workOf } from '/js/traderoute/route-work.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { EditedParts } from '/js/traderoute/mission-form-edits.js' */
/** @import { MissionFlight } from '/js/traderoute/mission-flight.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { StorableRoute } from '/js/traderoute/route-content.js' */
/** @import { ComputedRoute, FleetSearch } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */
/** @typedef {ApiDto<'MissionRouteSummary'>} MissionRoute */
/** @typedef {ApiDto<'MissionRouteDetail'>} MissionRouteDetail */
/** @typedef {ApiDto<'MeasuringDrivesDto'>} Drives */

/**
 * What an opened tile works with.
 *
 * @typedef {object} PanelPorts
 * @property {string} missionId the mission
 * @property {RouteChoices} choices the choices, which know the terminals and commodities
 * @property {() => MissionRoutes} routes the mission's routes as last read
 * @property {MissionFlight} flight the flight of the route
 * @property {(answer?: MissionRoutes) => Promise<void>} onChanged reads the routes anew after one
 *     changed or was out of date; a write that answered with them hands them over
 */

/**
 * What a computed route replaces the stored plan with, besides its content.
 *
 * @typedef {object} NewPlan
 * @property {(string | undefined)[] | null} fleet the units it is computed for, null for the stored
 *     fleet
 * @property {number | undefined} contentVersion the version of the plan it was computed from
 * @property {Partial<EditedParts>} held the changes of the form it holds
 */

/**
 * What the tile did when a button was pressed.
 *
 * @typedef {object} Moment
 * @property {symbol | null} asking the last press that computes a route for the second tab
 * @property {FleetSearch | null} search the search whose route is stored, null for another route
 */

/**
 * The actions of every reader, those that plan a route anew and the other ones of a manager, each
 * with the name of its text.
 */
const READER_ACTIONS = { save: 'action.saveOwn', unit: 'action.unit', share: 'action.share' };
const PLANNING_ACTIONS = { edit: 'action.edit', optimise: 'mission.action.optimise' };
const MANAGER_ACTIONS = {
    rename: 'mission.action.rename',
    remove: 'mission.action.remove',
};

/**
 * Turns a ship of the stored plan into the ship of a job, which the route card is drawn from.
 *
 * @param {ApiDto<'MissionRouteShip'>} ship the ship as the plan names it
 * @returns {ApiDto<'RouteJobShip'>} the same ship, without the box sizes the plan does not name
 */
function plannedShip({ shipTypeId, plannedScu = 0, reservedScu = 0, scuEstimated, drive }) {
    const values = { scu: plannedScu + reservedScu, containerSizes: [], scuEstimated, drive };
    return { shipTypeId, plannedScu, values };
}

/** Shows one mission route and does what its buttons ask for. */
export class MissionRoutePanel {
    /**
     * @param {string} routeId the route
     * @param {PanelPorts} ports what the tile works with
     */
    constructor(routeId, ports) {
        this.routeId = routeId;
        this.ports = ports;
        this.url = storedRouteUrl('mission', { id: routeId, missionId: ports.missionId });
        /** @type {'plan' | 'today'} */
        this.shown = 'plan';
        /**
         * The tab that was brought into view last, so that a redraw leaves the strip where it is.
         *
         * @type {'plan' | 'today'}
         */
        this.revealed = this.shown;
        this.detail = /** @type {MissionRouteDetail | null} */ (null);
        /** The read the shown plan came from, and the content version of that plan. */
        this.shownRead = { number: 0, version: 0 };
        /** @type {Map<string, Drives>} */
        this.drives = new Map();
        /**
         * The last press that computes today's route or a search, null until one was asked for since the
         * mission was opened.
         */
        this.asking = /** @type {symbol | null} */ (null);
        /** Settles once the last search ended or was refused. */
        this.searching = /** @type {Promise<boolean> | null} */ (null);
        /** Whether the plan is read, after which today's route is asked for. */
        this.isOpening = false;
        /** Whether the plan was frozen when the routes were read last. */
        this.wasFrozen = this.isFrozen();
        this.alone = oneAtATime();
        /** Removing does not wait for a running write: its question comes at once. */
        this.aloneRemoving = oneAtATime();
        /** Whether the manager took the route out of the mission, once that is known. */
        this.removal = Promise.resolve(false);
        /** Whether the tile was closed, after which it starts no job. */
        this.left = false;
        this.box = document.createElement('div');
        this.box.className = 'mission-route__plan';
        krtHtml.set(
            this.box,
            krtHtml`<div class="route-actions" data-panel-actions></div>
            <div data-panel-flight></div>
            <div class="alert alert-info route-status" role="status" hidden></div>
            <div class="tab-nav" role="tablist" aria-label="${routeText('mission.tabs')}" data-panel-tabs></div>
            <div data-panel-shown></div>
            <form class="no-track mission-route__fleet" data-panel-fleet novalidate></form>`,
        );
        this.form = new MissionRouteForm(
            /** @type {HTMLFormElement} */ (this.box.querySelector('[data-panel-fleet]')),
            {
                route: () => this.route(),
                mission: () => ports.routes(),
                detail: () => this.detail,
                drives: this.drives,
                searchStops: ports.choices.limits.searchStops,
            },
        );
        this.tabs = /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-tabs]'));
        /** Draws the tile, after a press on it ended. */
        this.draw = heldDraw(this.box, () => this.render());
        this.plan = document.createElement('div');
        this.plan.className = 'route-result';
        this.box.querySelector('[data-panel-shown]')?.append(this.plan);
        /** The ratings at the stops of the stored plan while the mission is not over (REQ-TRADE-131). */
        this.ratings = new RouteRatings(
            this.plan,
            ports.choices,
            { read: readRatings, report: openReportDialog, placePages: false },
            () => this.draw(),
        );
        this.today = document.createElement('div');
        this.today.className = 'route-result';
        this.follow = bindStopIndex(this.plan);
        const { missionId } = ports;
        this.maps = new RouteMaps(this.plan, {
            href: (system) => mapUrl({ kind: 'mission', id: routeId, missionId }, system),
        });
        this.view = missionView(
            /** @type {HTMLElement} */ (this.box.querySelector('.route-status')),
            this.today,
            ports.choices,
            {
                buttons: ({ job }) => (this.plans() && job ? [this.adoption()] : []),
                onAction: (action) => {
                    if (action === 'again') void this.recompute();
                    else void this.alone(() => this.adopt());
                },
                fleet: () => this.computedShips(),
                onRefused: (refusal) => {
                    const { shortSearchStops } = ports.choices.limits;
                    if (this.isOpening) {
                        showFrontendErrorToast(refusalText(refusal, shortSearchStops));
                    }
                    return false;
                },
                onDrawn: () => this.drawTabs(),
            },
        );
        this.bind();
    }

    /** Hears the buttons, the tabs and the form of the tile. */
    bind() {
        this.box.addEventListener('click', (event) => {
            const button = /** @type {HTMLElement} */ (event.target).closest('button');
            const { missionTab, missionAction, missionFlight } = button?.dataset ?? {};
            if (missionTab) this.show(missionTab === 'today' ? 'today' : 'plan');
            if (missionAction) void this.act(missionAction);
            if (missionFlight) void this.ports.flight.act(missionFlight);
        });
        this.form.element.addEventListener('submit', (event) => {
            event.preventDefault();
            const { submitter } = /** @type {SubmitEvent} */ (event);
            void this.alone(() => this.applyFleet(/** @type {HTMLButtonElement} */ (submitter)));
        });
    }

    /** @returns {boolean} whether the member manages the mission */
    manages() {
        return this.ports.routes().manageable === true;
    }

    /** @returns {boolean} whether the mission is over, which keeps its routes as they were planned */
    isFrozen() {
        return this.ports.routes().frozen === true;
    }

    /** @returns {boolean} whether the member may plan the route anew */
    plans() {
        return this.manages() && !this.isFrozen();
    }

    /** @returns {MissionRoute} the route as last read */
    route() {
        return (
            this.ports.routes().routes?.find(({ id }) => id === this.routeId) ??
            this.detail?.summary ??
            {}
        );
    }

    /** @returns {ReturnType<typeof plannedShips>} the ships of the stored plan */
    ships() {
        return plannedShips(this.route());
    }

    /**
     * Names the units of a fleet.
     *
     * @param {string[]} unitIds the units
     * @returns {ReturnType<typeof plannedShips>} the ships
     */
    fleetNames(unitIds) {
        const units = this.ports.routes().units ?? [];
        return unitIds.map((unitId) => {
            const unit = units.find(({ id }) => id === unitId);
            return { name: unit?.name ?? '', own: unit?.aboard === true };
        });
    }

    /** @returns {ReturnType<typeof plannedShips>} the ships the route on the second tab is computed for */
    computedShips() {
        const { search, ships } = this.view.work;
        if (search) return this.fleetNames(search.units);
        return (this.outdated() && ships) || this.ships();
    }

    /** @returns {boolean} whether the stored plan changed since today's route was asked for */
    outdated() {
        return this.view.work.source?.contentVersion !== this.route().contentVersion;
    }

    /**
     * Names the button that stores today's route, or that computes it anew once the plan it is based
     * on changed.
     *
     * @returns {import('/js/traderoute/route-result.js').RouteButton} the button
     */
    adoption() {
        if (this.outdated()) {
            return { id: 'again', key: 'mission.action.again', kind: 'btn--cta', disabled: false };
        }
        const { work } = this.view;
        const { status, result } = stateOf(work)?.job ?? {};
        return {
            id: 'adopt',
            key: work.search ? 'mission.action.adoptSearch' : 'mission.action.adopt',
            kind: 'btn--cta',
            disabled: status !== 'COMPLETED' || result?.deviations?.computable === false,
        };
    }

    /** Closes the tile, which follows its job and goes on with an action no more. */
    leave() {
        this.left = true;
        dropWish(({ of, from }) => of === this.routeId && from !== CREW);
        this.view.leave();
    }

    /**
     * Reads the stored plan and lets a job plan its cargo on today's data, unless the mission is over or
     * a search that is asked for before it was read finds something else to show.
     */
    async open() {
        void this.ports.flight.read();
        const asking = Symbol('open');
        this.asking = asking;
        this.isOpening = true;
        const isRead = await this.read();
        const isNeeded = isRead && (this.asking === asking || !(await this.showsSearch()));
        this.isOpening = false;
        if (!isRead || this.isFrozen()) {
            if (this.asking === asking) this.asking = null;
            return;
        }
        if (!isNeeded || this.left) return;
        this.asking ??= asking;
        await showComputed(this.view, `${this.url}/open`, undefined, {
            source: this.source(null),
            ships: this.ships(),
        });
    }

    /**
     * Waits for the searches that are asked for.
     *
     * @returns {Promise<boolean>} whether the second tab shows a job, false when all were refused
     */
    async showsSearch() {
        /** @type {Promise<boolean> | null} */
        let last;
        do {
            last = this.searching;
            await last;
        } while (last !== this.searching);
        return this.view.work.job !== null;
    }

    /** Computes today's route or the search once more, on the plan as it is stored now. */
    async recompute() {
        await (this.view.work.search ? this.optimise() : this.open());
    }

    /**
     * Reads the stored plan and draws the tile. An answer that is older than the shown one, by the
     * version of the plan or for the same plan by the order of the reads, is left out.
     *
     * @returns {Promise<boolean>} whether the plan was read
     */
    async read() {
        /** @type {MissionRouteDetail} */
        let detail;
        const number = beginAsk();
        try {
            detail = await busyWhile(this.plan, () => krtFetch.getJson(this.url));
        } catch (_ignored) {
            if (!this.left) showFrontendErrorToast(routeText('mission.failed'));
            return false;
        }
        const { contentVersion: version = 0 } = detail.summary ?? {};
        const shown = this.shownRead;
        if (version > shown.version || (version === shown.version && number > shown.number)) {
            this.detail = detail;
            this.shownRead = { number, version };
        }
        this.draw();
        if (this.plans()) await this.readDrives();
        return true;
    }

    /** Reads the drives of the mission's ship types and draws the fleet with them. */
    async readDrives() {
        const units = this.ports.routes().units ?? [];
        const types = new Set(
            units.filter(({ obstacle }) => !obstacle).map((unit) => unit.shipTypeId),
        );
        const missing = [...types].filter((type) => type && !this.drives.has(type));
        await Promise.allSettled(
            missing.map(async (type = '') => this.drives.set(type, await readDrives(type))),
        );
        if (missing.length > 0) this.draw();
    }

    /** Draws the actions, the tabs, the shown plan and the fleet. */
    render() {
        const actions = {
            ...READER_ACTIONS,
            ...(this.plans() ? PLANNING_ACTIONS : {}),
            ...(this.manages() ? MANAGER_ACTIONS : {}),
        };
        const bar = /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-actions]'));
        patchHtml(
            bar,
            krtHtml`${flightActions(this.route(), this.ports.routes().frozen === true).map(
                (action) =>
                    flightButton(
                        action,
                        this.route(),
                        action === 'start' || action === 'join' ? 'btn--cta' : 'btn-outline',
                    ),
            )}${Object.entries(actions).map(
                ([action, key]) =>
                    krtHtml`<button type="button" class="btn ${
                        action === 'remove' ? 'btn-quiet-danger' : 'btn-ghost'
                    }" data-mission-action="${action}">${routeText(key)}</button>`,
            )}${
                this.manages() || this.isFrozen()
                    ? ''
                    : krtHtml`<p class="form-hint">${routeText('mission.managerDecides')}</p>`
            }`,
        );
        patchHtml(
            /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-flight]')),
            krtHtml`${this.ports.flight.markup(this.ports.choices)}`,
        );
        this.renderPlan();
        this.show(this.shown);
        if (this.view.work.job) this.view.renderResult();
        this.form.draw();
    }

    /**
     * Draws the stored plan with the ships it was read with, unless the known ones are its own. The plan
     * of a mission that is over shows no ratings (REQ-TRADE-197).
     */
    renderPlan() {
        const { plan, summary, frozen } = this.detail ?? {};
        if (!plan) return;
        const ratings = frozen ? undefined : this.ratings;
        this.ratings.follow(ratings ? (plan.stops ?? []) : [], { asked: this.shownRead.number });
        const route = ratings?.complete(plan) ?? plan;
        const known = this.route();
        const isKnown = known.contentVersion === this.shownRead.version;
        const planned = isKnown ? known : (summary ?? known);
        const { ships = [] } = planned;
        patchHtml(
            this.plan,
            krtHtml`${stopIndex(route)}${routeCard(
                {
                    route,
                    job: { ships: ships.map(plannedShip) },
                    choices: this.ports.choices,
                    ratings,
                    fleet: plannedShips(planned),
                    mapped: true,
                },
                [],
            )}`,
        );
        this.maps.show(route);
        showPlaceSymbols(this.plan);
    }

    /**
     * Shows the stored plan or the route computed on today's data. Only one is part of the page, for
     * both use the same ids. A frozen plan has no other one beside it.
     *
     * @param {'plan' | 'today'} wanted what to show
     */
    show(wanted) {
        const shown = this.isFrozen() ? 'plan' : wanted;
        this.shown = shown;
        this.drawTabs();
        const place = /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-shown]'));
        if (this.isFrozen()) {
            this.tabs.remove();
        } else {
            if (!this.box.contains(this.tabs)) place.before(this.tabs);
            this.revealShown();
        }
        const part = shown === 'plan' ? this.plan : this.today;
        if (!place.contains(part)) {
            place.replaceChildren(part);
            if (shown === 'today') this.view.attached();
        }
        if (shown === 'plan') this.follow();
    }

    /** Brings the shown tab into view once it is another one. */
    revealShown() {
        const { shown } = this;
        if (shown === this.revealed) return;
        this.revealed = shown;
        revealTab(
            /** @type {HTMLElement} */ (this.tabs.querySelector(`[data-mission-tab="${shown}"]`)),
        );
    }

    /** Draws the two tabs, of which the second names what its route was computed for. */
    drawTabs() {
        const { shown } = this;
        patchHtml(
            this.tabs,
            krtHtml`${['plan', 'today'].map(
                (tab) =>
                    krtHtml`<button type="button" role="tab" class="tab${tab === shown ? ' active' : ''}" aria-selected="${
                        tab === shown
                    }" data-mission-tab="${tab}">${routeText(
                        tab === 'today' && this.view?.work.search
                            ? 'mission.tab.search'
                            : `mission.tab.${tab}`,
                    )}</button>`,
            )}`,
        );
    }

    /**
     * Takes another state of the mission's routes and reads the plan anew with today's ratings. Once the
     * mission is over only the stored plan stays; opened again, it is computed on today's data.
     */
    async refresh() {
        const isFrozen = this.isFrozen();
        if (isFrozen && !this.wasFrozen) this.freeze();
        this.wasFrozen = isFrozen;
        this.draw();
        if (isFrozen || this.asking || this.isOpening) await this.read();
        else void this.open();
    }

    /** Drops what was computed or changed beside the stored plan. */
    freeze() {
        this.view.forget();
        this.asking = null;
        this.searching = null;
        this.shown = 'plan';
        this.form.discard();
    }

    /**
     * Names the mission route as the source of a computed one.
     *
     * @param {ComputedRoute | null} computed the computed route that shows it unedited
     * @param {MissionRoute} [route] the route as it was when the computed one was asked for
     * @returns {ReturnType<typeof missionSource>} the source
     */
    source(computed, route = this.route()) {
        return missionSource(this.ports.missionId, route, computed);
    }

    /**
     * Does what a button asks for.
     *
     * @param {string} action the action
     */
    async act(action) {
        const name = this.route().name ?? '';
        if (action === 'optimise') return this.optimise();
        if (action === 'rename') return this.rename();
        if (action === 'remove') return this.aloneRemoving(() => this.remove());
        if (action === 'edit') return this.edit();
        if (action === 'unit') return this.toUnit(name);
        const storable = await askLast(this.wish(action), () => this.copy());
        if (!storable) return;
        if (action === 'share') {
            openShareDialog({ source: storable.route }, name, storable.content);
        }
        if (action === 'save') {
            openSaveDialog(storable, name, this.ports.choices.limits.savedRoutes, () => {});
        }
    }

    /**
     * Names what an action of this tile waits for.
     *
     * @param {string} what the action
     * @returns {import('/js/kernel/last-wish.js').Wish} the wish
     */
    wish(what) {
        return { what, of: this.routeId };
    }

    /**
     * Computes a copy of the stored plan that can be stored elsewhere.
     *
     * @returns {Promise<StorableRoute>} the copy
     */
    async copy() {
        const { job, route } = await computeRoute(`${this.url}/copy`);
        return { route, content: contentOf(job, route.routeIndex) };
    }

    /**
     * Asks for the unit that gets a copy of the route.
     *
     * @param {string} name the name of the route
     */
    async toUnit(name) {
        const found = await askLast(this.wish('unit'), () =>
            Promise.all([this.copy(), readUnits()]),
        );
        if (!found) return;
        const [storable, targets] = found;
        openUnitDialog(storable, name, { targets }, () => {});
    }

    /** Opens the route in the planner, which writes it back to the mission. */
    async edit() {
        const before = this.route();
        const found = await askLast(this.wish('edit'), () => computeRoute(`${this.url}/open`));
        if (!found || this.isFrozen()) return;
        const { job, route } = found;
        const draft = draftOf(job.request);
        const work = workOf(draft, this.source(route, before));
        storeWork(() => window.sessionStorage, { ...work, job, asked: draftOf(job.request) });
        window.location.assign(PLANNER_PAGE);
    }

    /** Asks for another name and note. */
    rename() {
        const { name = '', note, labelVersion = 0 } = this.route();
        openRenameDialog(
            'mission',
            {
                id: this.routeId,
                missionId: this.ports.missionId,
                name,
                note: note ?? '',
                labelVersion,
            },
            () => void this.ports.onChanged(),
        );
    }

    /** Asks whether to take the route out of the mission and does so. */
    async remove() {
        dropWish();
        const { routesVersion } = this.ports.routes();
        const sure = await showKrtConfirm(
            routeText('mission.remove.title'),
            routeText('mission.remove.text', this.route().name ?? ''),
            routeText('mission.action.remove'),
        );
        if (!sure) return;
        const removing = this.write('DELETE', `${this.url}?routesVersion=${routesVersion}`, {
            done: 'mission.remove.done',
            reread: async () => {
                const today = await readMissionRoutes(this.ports.missionId);
                return today.routes?.some(({ id }) => id === this.routeId) ? null : today;
            },
        });
        this.removal = removing.then(({ ok }) => ok);
        const left = await removing;
        if (left.ok) await this.ports.onChanged(left.body ?? undefined);
    }

    /** Searches the best routes for the chosen fleet around the fixed stops. */
    async optimise() {
        dropWish();
        if (this.form.refuseOutdated()) return;
        const fleet = this.chosenFleet();
        if (!fleet) return;
        const { fleet: chosen, pins } = this.form.edits.upToNow();
        const search = {
            units: fleet.map(({ unitId }) => /** @type {string} */ (unitId)),
            held: { fleet: chosen, pins },
        };
        this.asking = Symbol('search');
        this.show('today');
        this.searching = showComputed(
            this.view,
            `${missionRoutesUrl(this.ports.missionId)}/search`,
            { fleet, routeId: this.routeId, pinnedTerminalIds: this.form.pins() },
            { source: this.source(null), search },
        );
        await this.searching;
    }

    /**
     * Reads the chosen fleet and says so when nobody flies.
     *
     * @returns {ReturnType<MissionRouteForm['fleet']> | null} the entries, or null for an empty fleet
     */
    chosenFleet() {
        const fleet = this.form.fleet();
        if (fleet.length > 0) return fleet;
        showFrontendErrorToast(routeText('mission.fleet.empty'));
        return null;
    }

    /**
     * Plans the cargo for the chosen fleet and stop times and stores the plan.
     *
     * @param {HTMLButtonElement} submitter the pressed button
     */
    async applyFleet(submitter) {
        if (this.form.refuseOutdated()) return;
        const { form } = this;
        const { version: contentVersion } = form;
        const moment = { asking: this.asking, search: null };
        const { fleet: chosen, times } = form.edits.upToNow();
        const none = !this.route().fleetSelected && form.fleet().length === 0;
        const fleet = none ? null : this.chosenFleet();
        if (!none && !fleet) return;
        submitter.disabled = true;
        const found = await computeRoute(`${this.url}/plan`, {
            fleet,
            stopTimes: form.stopTimes(),
        }).catch(async (error) => ((await this.removal) ? null : tellFailure(error)));
        submitter.disabled = false;
        if (!found || (await this.removal) || this.isFrozen()) return;
        const { job, route } = found;
        const planned = { route, content: contentOf(job, route.routeIndex) };
        const units = fleet?.map(({ unitId }) => unitId) ?? null;
        const held = { fleet: chosen, times };
        await this.store(planned, { fleet: units, contentVersion, held }, moment);
    }

    /**
     * Stores the shown route as the mission's plan, unless the tile was closed before it could be. A
     * route that had to be computed anew only shows, so that the manager sees it before it replaces
     * the plan.
     */
    async adopt() {
        const { source, search = null } = this.view.work;
        const moment = { asking: this.asking, search };
        const storable = await this.view.writable(() => !this.left && !this.isFrozen());
        if (!storable) return;
        const plan = {
            fleet: search?.units ?? null,
            contentVersion: source?.contentVersion ?? undefined,
            held: search?.held ?? {},
        };
        await this.store(storable, plan, moment);
    }

    /**
     * Replaces the stored plan and shows it, unless another route was asked for since the press. A
     * stored route of a search counts as today's from then on.
     *
     * @param {StorableRoute} storable the computed route
     * @param {NewPlan} plan what else it says
     * @param {Moment} pressed what the tile did at the press
     */
    async store({ route: source, content }, { fleet, contentVersion, held }, pressed) {
        const { missionId } = this.ports;
        const stored = this.route();
        const isBase = stored.contentVersion === contentVersion;
        const units = fleet ?? (isBase ? unitsOf(stored) : null);
        const replaced = { id: this.routeId, missionId, contentVersion, units };
        const { ok, body } = await this.write('PUT', `${this.url}/content`, {
            payload: { source, contentVersion, fleet },
            done: 'mission.stored',
            reread: () => replacedRoute('mission', replaced, content),
            isMoot: () => this.removal,
        });
        if (!ok) return;
        this.form.stored(held, contentVersion, body?.summary?.contentVersion);
        if (this.asking === pressed.asking) this.shown = 'plan';
        const { work } = this.view;
        if (pressed.search && work.search === pressed.search) {
            work.ships = this.fleetNames(pressed.search.units);
            work.search = null;
        }
        await this.ports.onChanged();
    }

    /**
     * Writes a change. One that was based on an older state, or whose outcome nobody knows, lets the tab
     * read the routes anew.
     *
     * @param {'PUT' | 'DELETE'} method how
     * @param {string} url where
     * @param {{ payload?: unknown, done: string, reread: () => Promise<unknown>,
     *     isMoot?: () => Promise<boolean> }} change the body, the text that confirms it, the read that
     *     tells whether it holds, and whether the manager removed the route meanwhile, about which the
     *     page then says nothing
     * @returns {Promise<{ ok: boolean, body?: any }>} whether it was stored, and the answer
     */
    async write(method, url, { payload, done, reread, isMoot = async () => false }) {
        const answer = await routeFetch.write({
            method,
            url,
            payload,
            toast: false,
            errorMessage: routeText('mission.failed'),
            submitter: false,
            reread,
            onError: isMoot,
            dialog: {
                say: async (message) => {
                    if (!(await isMoot())) sayOnPage(message);
                },
            },
        });
        if (answer.ok && !(await isMoot())) showFrontendSuccessToast(routeText(done));
        const isOpen = isConflict(answer.status, answer.body) || isLost(answer.status);
        if (!answer.ok && isOpen) await this.ports.onChanged();
        return answer;
    }
}
