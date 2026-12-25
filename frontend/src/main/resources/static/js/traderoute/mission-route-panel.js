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
import { showFrontendErrorToast, showKrtConfirm } from '/js/kernel/toast.js';
import {
    fleetTable,
    plannedFleet,
    readFleet,
    readStopTimes,
    stopTimes,
} from '/js/traderoute/mission-fleet-form.js';
import { computeRoute } from '/js/traderoute/mission-route-jobs.js';
import { plannedShips } from '/js/traderoute/mission-route-tile.js';
import { missionView, showComputed } from '/js/traderoute/mission-route-view.js';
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
 * @property {() => void} onChanged hears that a route changed or is out of date
 */

/** The answer to a write that is based on an older state. */
const OUT_OF_DATE = 409;

/** The page of the planner. */
const PLANNER_PAGE = '/trade-routes';

/** The actions of every reader and those of a manager, each with the name of its text. */
const READER_ACTIONS = { save: 'action.saveOwn', unit: 'action.unit', share: 'action.share' };
const MANAGER_ACTIONS = {
    edit: 'action.edit',
    optimise: 'mission.action.optimise',
    rename: 'mission.action.rename',
    remove: 'mission.action.remove',
};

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
        /** @type {string[] | null} */
        this.searched = null;
        /** @type {Map<string, Drives>} */
        this.drives = new Map();
        /** Whether the fleet form holds changes that are not stored. */
        this.touched = false;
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
                buttons: ({ job }) => (this.manages() && job ? [this.adoption()] : []),
                onAction: () => this.adopt(),
                fleet: () => (this.searched ? this.fleetNames(this.searched) : this.ships()),
            },
        );
        this.bind();
    }

    /** Hears the buttons, the tabs and the form of the tile. */
    bind() {
        this.box.addEventListener('click', (event) => {
            const { missionTab, missionAction } =
                /** @type {HTMLElement} */ (event.target).closest('button')?.dataset ?? {};
            if (missionTab) this.show(missionTab === 'today' ? 'today' : 'plan');
            if (missionAction) void this.act(missionAction);
        });
        this.form().addEventListener('submit', (event) => {
            event.preventDefault();
            void this.applyFleet(/** @type {HTMLButtonElement} */ (event.submitter));
        });
    }

    /** @returns {HTMLFormElement} the form with the fleet and the stop times */
    form() {
        return /** @type {HTMLFormElement} */ (this.box.querySelector('[data-panel-fleet]'));
    }

    /** @returns {boolean} whether the member manages the mission */
    manages() {
        return this.ports.routes().manageable === true;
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

    /** @returns {import('/js/traderoute/route-result.js').RouteButton} the button that stores the shown route */
    adoption() {
        const { job } = stateOf(this.view.work) ?? {};
        const { status, result } = job ?? {};
        return {
            id: 'adopt',
            key: this.searched ? 'mission.action.adoptSearch' : 'mission.action.adopt',
            kind: 'btn--cta',
            disabled: status !== 'COMPLETED' || result?.deviations?.computable === false,
        };
    }

    /** Reads the stored plan and lets a job plan its cargo on today's data. */
    async open() {
        this.searched = null;
        if (!(await this.read())) return;
        await showComputed(this.view, `${this.url}/open`, undefined, this.source(null));
    }

    /**
     * Reads the stored plan and draws the tile.
     *
     * @returns {Promise<boolean>} whether the plan was read
     */
    async read() {
        try {
            this.detail = await krtFetch.getJson(this.url);
        } catch (_ignored) {
            showFrontendErrorToast(routeText('mission.failed'));
            return false;
        }
        this.render();
        if (this.manages()) await this.readDrives();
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
        if (missing.length > 0 && !this.touched) this.renderFleet();
    }

    /** Draws the actions, the tabs, the shown plan and the fleet. */
    render() {
        const actions = this.manages() ? { ...READER_ACTIONS, ...MANAGER_ACTIONS } : READER_ACTIONS;
        const bar = /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-actions]'));
        krtHtml.set(
            bar,
            krtHtml`${Object.entries(actions).map(
                ([action, key]) =>
                    krtHtml`<button type="button" class="btn ${
                        action === 'remove' ? 'btn-quiet-danger' : 'btn-ghost'
                    }" data-mission-action="${action}">${routeText(key)}</button>`,
            )}${
                this.manages()
                    ? ''
                    : krtHtml`<p class="form-hint">${routeText('mission.managerDecides')}</p>`
            }`,
        );
        this.renderPlan();
        this.show(this.shown);
        this.renderFleet();
    }

    /** Draws the stored plan. */
    renderPlan() {
        const route = this.detail?.plan;
        if (!route) return;
        const { ships = [] } = this.route();
        krtHtml.set(
            this.plan,
            krtHtml`${stopIndex(route)}${routeCard(
                {
                    route,
                    job: { ships, request: draftOf(null) },
                    choices: this.ports.choices,
                    ratings: { at: () => krtHtml`` },
                    fleet: this.ships(),
                },
                [],
            )}`,
        );
    }

    /**
     * Shows the stored plan or the route computed on today's data. Only one is part of the page, for
     * both use the same ids.
     *
     * @param {'plan' | 'today'} shown what to show
     */
    show(shown) {
        this.shown = shown;
        const tabs = /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-tabs]'));
        krtHtml.set(
            tabs,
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
        /** @type {HTMLElement} */ (this.box.querySelector('[data-panel-shown]')).replaceChildren(
            shown === 'plan' ? this.plan : this.today,
        );
        if (shown === 'plan') this.follow();
    }

    /** Draws the fleet and the stop times, which a manager can change. */
    renderFleet() {
        const route = this.route();
        const manages = this.manages();
        this.touched = false;
        krtHtml.set(
            this.form(),
            krtHtml`<h4 class="section-title">${routeText('mission.fleet')}</h4>${
                route.fleetChanged ? krtHtml`<p>${routeText('mission.fleetChanged.hint')}</p>` : ''
            }${route.fleetSelected ? '' : krtHtml`<p>${routeText('mission.noFleet.hint')}</p>`}${
                manages
                    ? fleetTable(this.ports.routes().units ?? [], route, this.drives)
                    : plannedFleet(route)
            }${stopTimes(route.stopTimes, manages)}${
                manages
                    ? krtHtml`<div class="route-actions"><button type="submit" class="btn btn--cta">${routeText(
                          'mission.action.fleet',
                      )}</button></div>`
                    : ''
            }`,
        );
        this.form().oninput = () => (this.touched = true);
    }

    /**
     * Takes another state of the mission's routes.
     *
     * @param {MissionRoute} before the route as the tile showed it
     */
    async refresh(before) {
        const { contentVersion } = this.route();
        if (contentVersion !== before.contentVersion) await this.read();
        else if (!this.touched) this.render();
    }

    /**
     * Names the mission route as the source of a computed one.
     *
     * @param {ComputedRoute | null} computed the computed route that shows it unedited
     * @returns {ReturnType<typeof missionSource>} the source
     */
    source(computed) {
        return missionSource(this.ports.missionId, this.route(), computed);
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
        if (action === 'remove') return this.remove();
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
        const found = await computeRoute(`${this.url}/open`);
        if (!found) return;
        const { job, route } = found;
        const draft = draftOf(job.request);
        const work = workOf(draft, this.source(route));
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
            this.ports.onChanged,
        );
    }

    /** Asks whether to take the route out of the mission and does so. */
    async remove() {
        const sure = await showKrtConfirm(
            routeText('mission.remove.title'),
            routeText('mission.remove.text', this.route().name ?? ''),
            routeText('mission.action.remove'),
        );
        if (!sure) return;
        await this.write(
            'DELETE',
            `${this.url}?routesVersion=${this.ports.routes().routesVersion}`,
            {
                done: 'mission.remove.done',
            },
        );
    }

    /** Searches the best routes for the chosen fleet. */
    async optimise() {
        const fleet = this.chosenFleet();
        if (!fleet) return;
        this.searched = fleet.map(({ unitId }) => /** @type {string} */ (unitId));
        this.show('today');
        await showComputed(this.view, `${missionRoutesUrl(this.ports.missionId)}/search`, {
            fleet,
            routeId: this.routeId,
        });
    }

    /**
     * Reads the chosen fleet and says so when nobody flies.
     *
     * @returns {ReturnType<typeof readFleet> | null} the entries, or null for an empty fleet
     */
    chosenFleet() {
        const fleet = readFleet(this.form());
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
        const form = this.form();
        const none = !this.route().fleetSelected && readFleet(form).length === 0;
        const fleet = none ? null : this.chosenFleet();
        if (!none && !fleet) return;
        submitter.disabled = true;
        const found = await computeRoute(`${this.url}/plan`, {
            fleet,
            stopTimes: readStopTimes(form),
        });
        submitter.disabled = false;
        if (found) await this.store(found.route, fleet?.map(({ unitId }) => unitId) ?? null);
    }

    /**
     * Stores the shown route as the mission's plan. A route that had to be computed anew only shows,
     * so that the manager sees it before it replaces the plan.
     */
    async adopt() {
        const storable = await this.view.storable();
        if (storable && !storable.renewed) await this.store(storable.route, this.searched);
    }

    /**
     * Replaces the stored plan.
     *
     * @param {ComputedRoute} source the computed route
     * @param {(string | undefined)[] | null} fleet the units it is computed for, null for the stored
     *     fleet
     */
    async store(source, fleet) {
        this.touched = false;
        await this.write('PUT', `${this.url}/content`, {
            payload: { source, contentVersion: this.route().contentVersion, fleet },
            done: 'mission.stored',
        });
    }

    /**
     * Writes a change and lets the tab read the mission's routes anew.
     *
     * @param {'PUT' | 'DELETE'} method how
     * @param {string} url where
     * @param {{ payload?: unknown, done: string }} change the body and the text that confirms it
     */
    async write(method, url, { payload, done }) {
        await krtFetch.write({
            method,
            url,
            payload,
            successMessage: routeText(done),
            errorMessage: routeText('mission.failed'),
            submitter: false,
            onSuccess: () => {
                this.shown = 'plan';
                this.searched = null;
                this.ports.onChanged();
            },
            onError: (status) => {
                if (status === OUT_OF_DATE) this.ports.onChanged();
                return false;
            },
        });
    }
}
