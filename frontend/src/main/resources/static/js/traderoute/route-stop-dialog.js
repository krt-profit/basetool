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

/** The dialog that adds a stop to a route (REQ-TRADE-053, REQ-TRADE-054). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { openOwnDialog } from '/js/kernel/own-dialog.js';
import { openedFor } from '/js/traderoute/own-dialog.js';
import { CandidatePanel } from '/js/traderoute/route-candidate-panel.js';
import { editStops, isAppended } from '/js/traderoute/route-stops.js';
import { terminalList, terminalsFor } from '/js/traderoute/route-terminal-search.js';
import { routeText } from '/js/traderoute/route-text.js';
import { holdShown } from '/js/traderoute/route-work.js';

/** @import { OpenedFor } from '/js/traderoute/own-dialog.js' */
/** @import { RouteEditor } from '/js/traderoute/route-editor.js' */
/** @import { JobPorts } from '/js/traderoute/route-job.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/**
 * What the dialog is opened for.
 *
 * @typedef {object} PlaceForStop
 * @property {number} position where the stop goes
 * @property {boolean} appended whether it follows the last stop
 * @property {RouteDraft} request the request of the route
 * @property {Set<string>} taken the terminals on the route already
 */

/** The id of the dialog. */
const DIALOG = 'route-stop-modal';

/** The fewest stops before an appended one that leave earlier cargo to hold. */
const LEAST_TO_HOLD = 2;

/**
 * Finds a part of the dialog.
 *
 * @template {HTMLElement} [T=HTMLElement]
 * @param {string} id its id
 * @returns {T} the part, which the page's template provides
 */
function dialogPart(id) {
    return /** @type {T} */ (document.getElementById(id));
}

/**
 * Names the button that takes a terminal.
 *
 * @param {boolean} appended whether the stop follows the last one
 * @returns {string} the name of its text
 */
const verbOf = (appended) => (appended ? 'candidate.append' : 'candidate.insert');

/** Lets a member choose a terminal for a further stop. */
export class StopDialog {
    /**
     * @param {RouteEditor} editor edits the shown route
     * @param {Pick<JobPorts, 'fetch' | 'later' | 'cancel'> & { storage: () => Storage }} ports what
     *     the ranking works with
     */
    constructor(editor, ports) {
        this.editor = editor;
        this.choices = editor.choices;
        this.panel = new CandidatePanel(dialogPart('route-stop-panel'), editor.choices, ports);
        this.opening = /** @type {OpenedFor<PlaceForStop> | null} */ (null);
        const search = /** @type {HTMLInputElement} */ (dialogPart('route-stop-search'));
        search.addEventListener('input', () => this.renderSearch());
        const dialog = dialogPart(DIALOG);
        dialog.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('[data-route-take]');
            if (button) this.take(button.getAttribute('data-route-take') ?? '');
        });
        dialog.addEventListener('close', () => this.panel.leave());
    }

    /**
     * Opens the dialog for a position.
     *
     * @param {number} position where the stop goes
     * @param {string} [soldCommodityId] the commodity the stop has to buy
     */
    open(position, soldCommodityId) {
        const { editor } = this;
        const route = editor.route();
        const { job, asked } = editor.state();
        const stops = editStops(route);
        const request = asked ?? editor.work.draft;
        const appended = isAppended(route, position, request.endTerminalId);
        const fixedEnd = position < stops.length;
        const name = (/** @type {number} */ index) => route.stops?.[index]?.terminalName ?? '';
        dialogPart('route-stop-where').textContent = !appended
            ? routeText('where.between', name(position - 1), name(position))
            : fixedEnd
              ? routeText('where.beforeEnd', name(position))
              : routeText('where.after', name(position - 1));
        const taken = new Set(stops.map(({ terminalId }) => terminalId));
        /** @type {HTMLInputElement} */ (dialogPart('route-stop-search')).value = '';
        this.opening = openedFor(
            openOwnDialog(DIALOG, { focus: dialogPart('route-stop-panel') }),
            { position, appended, request, taken },
            holdShown(editor.work),
        );
        this.renderSearch();
        this.panel.show({
            ...editor.basis(),
            position,
            soldCommodityId,
            request,
            taken,
            appended,
            holdable:
                appended && !soldCommodityId && stops.length - (fixedEnd ? 1 : 0) >= LEAST_TO_HOLD,
            stops: (route.stops ?? []).length,
            ships: (job.ships ?? []).length,
            verb: verbOf(appended),
        });
    }

    /** Draws what the search for a terminal finds. */
    renderSearch() {
        const about = this.opening?.current();
        if (!about) return;
        const { value } = /** @type {HTMLInputElement} */ (dialogPart('route-stop-search'));
        const found = terminalsFor(this.choices, value);
        krtHtml.set(
            dialogPart('route-stop-found'),
            found.length > 0
                ? terminalList(found, about.request, about.taken, verbOf(about.appended))
                : krtHtml`<p class="form-hint">${value.trim() ? routeText('search.none') : ''}</p>`,
        );
    }

    /**
     * Adds the chosen terminal.
     *
     * @param {string} id the terminal
     */
    take(id) {
        const name = this.choices.terminal(id)?.name ?? '';
        const hold = this.panel.holds();
        const about = this.opening?.settle();
        if (!about) return;
        this.editor.insert(
            about.position,
            { id, name },
            about.appended ? 'appended' : 'inserted',
            hold,
        );
    }
}
