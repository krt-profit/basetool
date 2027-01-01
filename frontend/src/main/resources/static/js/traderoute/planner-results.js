/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2027 Lucas Greuloch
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

/** Connects the result, stop editor and actions to the planner's existing request. */

import { showKrtConfirm } from '/js/kernel/toast.js';
import { fly } from '/js/traderoute/flight-start.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { askAboutConflict } from '/js/traderoute/route-conflict-dialog.js';
import {
    openMissionDialog,
    openSaveDialog,
    openShareDialog,
    openUnitDialog,
    readUnits,
} from '/js/traderoute/route-dialogs.js';
import { editDialogs } from '/js/traderoute/route-edit-dialogs.js';
import { RoutePlanner } from '/js/traderoute/route-planner.js';
import { readRatings } from '/js/traderoute/route-reads.js';
import { resumeWork } from '/js/traderoute/route-restore.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { routeFetch } from '/js/traderoute/route-write.js';

export { resumeWork };

/** @import { Beside } from '/js/traderoute/route-beside.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteForm } from '/js/traderoute/route-form.js' */
/** @import { AddedToMission, AddedToUnit, SavedAs } from '/js/traderoute/route-planner.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
/** @import { RouteView } from '/js/traderoute/route-view.js' */
/** @import { RouteWork } from '/js/traderoute/route-work.js' */

/**
 * Opens the dialog that saves the shown route.
 *
 * @param {RouteView} view the result
 * @param {SavedAs} onSaved hears of the saved route
 * @param {() => void} showSavedCount updates the count
 */
async function save(view, onSaved, showSavedCount) {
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

/**
 * Attaches the output controls to the form once for this page.
 *
 * @param {RouteForm} form the mounted form
 * @param {RouteChoices} choices the choices
 * @param {RouteWork} work the state of this tab
 * @param {{ part: (id: string) => HTMLElement, takeDraft: (draft: RouteDraft) => void,
 *     keepWork: (work: RouteWork) => void, storage: () => Storage, showSavedCount: () => void,
 *     openFlight: () => Promise<void> }} page the page's actions
 * @returns {RoutePlanner} the attached planner
 */
export function mountResults(form, choices, work, page) {
    const { part, takeDraft, keepWork, storage, showSavedCount, openFlight } = page;
    const result = part('route-result');
    return new RoutePlanner(
        {
            form,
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
            takeDraft,
            keepWork,
            storage,
            confirm: showKrtConfirm,
            ...editDialogs,
            save: (view, onSaved) => save(view, onSaved, showSavedCount),
            conflicted: askAboutConflict,
            share,
            toUnit,
            fly: (view) => fly(view, openFlight),
            toMission,
            follow: bindStopIndex(result),
            ratings: { read: readRatings, report: openReportDialog },
        },
    );
}
