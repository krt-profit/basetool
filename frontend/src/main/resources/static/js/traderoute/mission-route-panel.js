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

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { showFrontendErrorToast, showKrtConfirm } from '/js/kernel/toast.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { MissionRouteForm } from '/js/traderoute/mission-route-form.js';
import { computeRoute } from '/js/traderoute/mission-route-jobs.js';
import { plannedShips } from '/js/traderoute/mission-route-tile.js';
import { missionView, showComputed } from '/js/traderoute/mission-route-view.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import {
    openRenameDialog,
    openSaveDialog,
    openShareDialog,
    openUnitDialog,
} from '/js/traderoute/route-dialogs.js';
import { readDrives } from '/js/traderoute/route-reads.js';
import { draftOf } from '/js/traderoute/route-request.js';
import { routeCard } from '/js/traderoute/route-result.js';
import { missionSource } from '/js/traderoute/route-source.js';
import { bindStopIndex, stopIndex } from '/js/traderoute/route-stop-index.js';
import { routeText } from '/js/traderoute/route-text.js';
import { stateOf, storeWork, workOf } from '/js/traderoute/route-work.js';

/** @import { EditedParts } from '/js/traderoute/mission-form-edits.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteView } from '/js/traderoute/route-view.js' */
/** @import { ComputedRoute } from '/js/traderoute/route-work.js' */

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
 * @property {(answer?: MissionRoutes) => Promise<void>} onChanged reads the routes anew after one
 *     changed or was out of date; a write that answered with them hands them over
 */

/**
 * A search for the fleet.
 *
 * @typedef {object} FleetSearch
 * @property {string[]} units the units it was asked for
 * @property {Partial<EditedParts>} held the changes of the form its route holds
 */

/** The answer to a write that is based on an older state. */
const OUT_OF_DATE = 409;

/** The page of the planner. */
const PLANNER_PAGE = '/trade-routes';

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
        this.detail = /** @type {MissionRouteDetail | null} */ (null);
        /** The content version of the plan that was read. */
        this.readVersion = /** @type {number | undefined} */ (undefined);
        this.searched = /** @type {FleetSearch | null} */ (null);
        /** @type {Map<string, Drives>} */
        this.drives = new Map();
        /** The content version the route computed on today's data started from. */
        this.based = /** @type {number | undefined} */ (undefined);
        /** Whether the plan was frozen when the routes were read last. */
        this.wasFrozen = this.isFrozen();
        /** Whether the plan is being read to compute it on today's data next. */
        this.isOpening = false;
        /** Whether a route or a search was asked for since the plan was frozen last. */
        this.isAsked = false;
        this.alone = oneAtATime();
        this.box = document.createElement('div');
        this.box.className = 'mission-route__plan';
        krtHtml.set(
            this.box,
            krtHtml`<div class="route-actions" data-panel-actions></div>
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
                plan: () => this.detail?.plan,
                drives: this.drives,
                searchStops: ports.choices.limits.searchStops,
            },
        );
        this.tabs = /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-tabs]'));
        /** Draws the tile, after a press on it ended. */
        this.draw = heldDraw(this.box, () => this.render());
        this.plan = document.createElement('div');
        this.plan.className = 'route-result';
        this.today = document.createElement('div');
        this.today.className = 'route-result';
        this.follow = bindStopIndex(this.plan);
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
                fleet: () => (this.searched ? this.fleetNames(this.searched.units) : this.ships()),
            },
        );
        this.bind();
    }

    /** Hears the buttons, the tabs and the form of the tile. */
    bind() {
        this.box.addEventListener('click', (event) => {
            const button = /** @type {HTMLElement} */ (event.target).closest('button');
            const { missionTab, missionAction } = button?.dataset ?? {};
            if (missionTab) this.show(missionTab === 'today' ? 'today' : 'plan');
            if (missionAction) void this.act(missionAction);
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

    /** @returns {boolean} whether the stored plan changed since today's route was asked for */
    outdated() {
        return this.based !== this.route().contentVersion;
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
        const { job } = stateOf(this.view.work) ?? {};
        const { status, result } = job ?? {};
        return {
            id: 'adopt',
            key: this.searched ? 'mission.action.adoptSearch' : 'mission.action.adopt',
            kind: 'btn--cta',
            disabled: status !== 'COMPLETED' || result?.deviations?.computable === false,
        };
    }

    /**
     * Reads the stored plan and lets a job plan its cargo on today's data, unless the mission is
     * over.
     */
    async open() {
        this.searched = null;
        this.isOpening = true;
        const isRead = await this.read();
        this.isOpening = false;
        if (!isRead || this.isFrozen()) return;
        this.isAsked = true;
        this.based = this.route().contentVersion;
        await showComputed(this.view, `${this.url}/open`, undefined, this.source(null));
    }

    /** Computes today's route or the search once more, on the plan as it is stored now. */
    async recompute() {
        await (this.searched ? this.optimise() : this.open());
    }

    /**
     * Reads the stored plan and draws the tile. An answer that is older than the plan it would replace
     * is left out.
     *
     * @returns {Promise<boolean>} whether the plan was read
     */
    async read() {
        /** @type {MissionRouteDetail} */
        let detail;
        try {
            detail = await krtFetch.getJson(this.url);
        } catch (_ignored) {
            showFrontendErrorToast(routeText('mission.failed'));
            return false;
        }
        const { contentVersion = 0 } = detail.summary ?? {};
        if (contentVersion >= (this.readVersion ?? 0)) {
            this.detail = detail;
            this.readVersion = contentVersion;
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
            krtHtml`${Object.entries(actions).map(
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
        this.renderPlan();
        this.show(this.shown);
        if (this.view.work.job) this.view.renderResult();
        this.form.draw();
    }

    /** Draws the stored plan with the ships it was read with, unless the known ones are its own. */
    renderPlan() {
        const { plan: route, summary } = this.detail ?? {};
        if (!route) return;
        const known = this.route();
        const planned = known.contentVersion === this.readVersion ? known : (summary ?? known);
        const { ships = [] } = planned;
        patchHtml(
            this.plan,
            krtHtml`${stopIndex(route)}${routeCard(
                {
                    route,
                    job: { ships: ships.map(plannedShip) },
                    choices: this.ports.choices,
                    ratings: { at: () => krtHtml`` },
                    fleet: plannedShips(planned),
                },
                [],
            )}`,
        );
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
        patchHtml(
            this.tabs,
            krtHtml`${['plan', 'today'].map(
                (tab) =>
                    krtHtml`<button type="button" role="tab" class="tab${tab === shown ? ' active' : ''}" aria-selected="${
                        tab === shown
                    }" data-mission-tab="${tab}">${routeText(
                        tab === 'today' && this.searched
                            ? 'mission.tab.search'
                            : `mission.tab.${tab}`,
                    )}</button>`,
            )}`,
        );
        const place = /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-shown]'));
        if (this.isFrozen()) this.tabs.remove();
        else if (!this.box.contains(this.tabs)) place.before(this.tabs);
        const part = shown === 'plan' ? this.plan : this.today;
        if (!place.contains(part)) place.replaceChildren(part);
        if (shown === 'plan') this.follow();
    }

    /**
     * Takes another state of the mission's routes and reads the plan anew unless it is the read one.
     * Once the mission is over only the stored plan stays; opened again, it is computed on today's
     * data.
     */
    async refresh() {
        const isFrozen = this.isFrozen();
        const isTurned = isFrozen !== this.wasFrozen;
        const isRead = this.route().contentVersion === this.readVersion;
        this.wasFrozen = isFrozen;
        if (isTurned && isFrozen) this.freeze();
        if (isTurned || isRead) this.draw();
        if (!isFrozen && !this.isAsked && !this.isOpening) void this.open();
        else if (!isRead) await this.read();
    }

    /** Drops what was computed or changed beside the stored plan. */
    freeze() {
        this.view.forget();
        this.isAsked = false;
        this.searched = null;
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
        if (action === 'remove') return this.alone(() => this.remove());
        if (action === 'edit') return this.edit();
        const found = await computeRoute(`${this.url}/copy`);
        if (!found) return;
        const { route } = found;
        if (action === 'share') openShareDialog({ source: route }, name);
        if (action === 'unit') await openUnitDialog(route, name, null, () => {});
        if (action === 'save') {
            await openSaveDialog(route, name, this.ports.choices.limits.savedRoutes, () => {});
        }
    }

    /** Opens the route in the planner, which writes it back to the mission. */
    async edit() {
        const before = this.route();
        const found = await computeRoute(`${this.url}/open`);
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
        const { routesVersion } = this.ports.routes();
        const sure = await showKrtConfirm(
            routeText('mission.remove.title'),
            routeText('mission.remove.text', this.route().name ?? ''),
            routeText('mission.action.remove'),
        );
        if (!sure) return;
        const left = await this.write('DELETE', `${this.url}?routesVersion=${routesVersion}`, {
            done: 'mission.remove.done',
        });
        if (left.ok) await this.ports.onChanged(left.body ?? undefined);
    }

    /** Searches the best routes for the chosen fleet around the fixed stops. */
    async optimise() {
        if (this.form.refuseOutdated()) return;
        const fleet = this.chosenFleet();
        if (!fleet) return;
        const { fleet: chosen, pins } = this.form.edits.upToNow();
        this.searched = {
            units: fleet.map(({ unitId }) => /** @type {string} */ (unitId)),
            held: { fleet: chosen, pins },
        };
        this.isAsked = true;
        this.based = this.route().contentVersion;
        this.show('today');
        await showComputed(this.view, `${missionRoutesUrl(this.ports.missionId)}/search`, {
            fleet,
            routeId: this.routeId,
            pinnedTerminalIds: this.form.pins(),
        });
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
        const { version } = form;
        const { fleet: chosen, times } = form.edits.upToNow();
        const none = !this.route().fleetSelected && form.fleet().length === 0;
        const fleet = none ? null : this.chosenFleet();
        if (!none && !fleet) return;
        submitter.disabled = true;
        const found = await computeRoute(`${this.url}/plan`, {
            fleet,
            stopTimes: form.stopTimes(),
        });
        submitter.disabled = false;
        if (!found || this.isFrozen()) return;
        await this.store(found.route, fleet?.map(({ unitId }) => unitId) ?? null, version, {
            fleet: chosen,
            times,
        });
    }

    /**
     * Stores the shown route as the mission's plan. A route that had to be computed anew only shows,
     * so that the manager sees it before it replaces the plan.
     */
    async adopt() {
        const { based, searched } = this;
        const storable = await this.view.storable();
        if (!storable || storable.renewed || this.isFrozen()) return;
        await this.store(storable.route, searched?.units ?? null, based, searched?.held ?? {});
    }

    /**
     * Replaces the stored plan.
     *
     * @param {ComputedRoute} source the computed route
     * @param {(string | undefined)[] | null} fleet the units it is computed for, null for the stored
     *     fleet
     * @param {number | undefined} contentVersion the version of the plan the route was computed from
     * @param {Partial<EditedParts>} held the changes of the form the route holds
     */
    async store(source, fleet, contentVersion, held) {
        const { ok, body } = await this.write('PUT', `${this.url}/content`, {
            payload: { source, contentVersion, fleet },
            done: 'mission.stored',
        });
        if (!ok) return;
        this.form.stored(held, contentVersion, body?.summary?.contentVersion);
        this.shown = 'plan';
        this.searched = null;
        await this.ports.onChanged();
    }

    /**
     * Writes a change. One that was based on an older state lets the tab read the routes anew.
     *
     * @param {'PUT' | 'DELETE'} method how
     * @param {string} url where
     * @param {{ payload?: unknown, done: string }} change the body and the text that confirms it
     * @returns {Promise<{ ok: boolean, body?: any }>} whether it was stored, and the answer
     */
    async write(method, url, { payload, done }) {
        const answer = await krtFetch.write({
            method,
            url,
            payload,
            successMessage: routeText(done),
            errorMessage: routeText('mission.failed'),
            submitter: false,
        });
        if (answer.status === OUT_OF_DATE) await this.ports.onChanged();
        return answer;
    }
}
