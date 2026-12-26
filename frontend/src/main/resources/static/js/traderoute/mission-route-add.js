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

/** The dialog that pulls a route into a mission (REQ-TRADE-097, REQ-TRADE-111). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { missionRoutesUrl } from '/js/traderoute/route-address.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { ComputedRoute } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */

/**
 * A computed route with the units it is computed for.
 *
 * @typedef {{ source: ComputedRoute, fleet: string[], title: string }} SearchedRoute
 */

/** The id of the dialog, which its parts begin with. */
const ADD_DIALOG = 'mission-route-add';

/** The addresses of the routes a member can pull in. */
const ROUTE_LISTS = /** @type {const} */ ({
    saved: '/api/proxy/trade-routes/saved',
    unit: '/api/proxy/trade-routes/unit',
});

/** What the request calls the route of each list. */
const NAMED = /** @type {const} */ ({ saved: 'savedRouteId', unit: 'unitRouteId' });

/**
 * Finds a part of the dialog.
 *
 * @template {HTMLElement} [T=HTMLElement]
 * @param {string} name its name
 * @returns {T} the part, which the page's template provides
 */
function dialogPart(name) {
    return /** @type {T} */ (document.getElementById(`${ADD_DIALOG}-${name}`));
}

/** @returns {'saved' | 'unit' | 'code'} the chosen kind of source */
function chosenKind() {
    const chosen = /** @type {HTMLInputElement | null} */ (
        dialogPart('form').querySelector('[name="mission-route-kind"]:checked')
    );
    return chosen?.value === 'unit' || chosen?.value === 'code' ? chosen.value : 'saved';
}

/** Offers the routes of the chosen kind, or the field for a code. */
async function showKind() {
    const kind = chosenKind();
    const list = /** @type {HTMLSelectElement} */ (dialogPart('route'));
    dialogPart('code-group').hidden = kind !== 'code';
    dialogPart('route-group').hidden = kind === 'code';
    if (kind === 'code') return;
    list.replaceChildren();
    dialogPart('none').hidden = true;
    /** @type {{ id?: string, name?: string, title?: string }[]} */
    let routes;
    try {
        routes = await krtFetch.getJson(ROUTE_LISTS[kind], { key: 'mission-route-list' });
    } catch (error) {
        if (/** @type {Error} */ (error).name !== 'AbortError') {
            showFrontendErrorToast(routeText('mission.add.failed'));
        }
        return;
    }
    if (chosenKind() !== kind) return;
    krtHtml.set(
        list,
        krtHtml`${routes.map(({ id, name, title }) => krtHtml`<option value="${id}" data-name="${name}">${name} · ${title}</option>`)}`,
    );
    dialogPart('none').hidden = routes.length > 0;
    takeName();
}

/** The name the dialog suggested last. */
let suggestion = '';

/** Suggests the name of the chosen route, unless the member typed another one. */
function takeName() {
    const list = /** @type {HTMLSelectElement} */ (dialogPart('route'));
    const name = /** @type {HTMLInputElement} */ (dialogPart('name'));
    if (name.value !== suggestion) return;
    suggestion = list.selectedOptions[0]?.dataset.name ?? '';
    name.value = suggestion;
}

/**
 * Names the chosen source.
 *
 * @param {SearchedRoute | null} searched the computed route, null for a stored one
 * @returns {Record<string, unknown>} the part of the request that names it
 */
function sourceOf(searched) {
    if (searched) return { source: searched.source, fleet: searched.fleet };
    const kind = chosenKind();
    return kind === 'code'
        ? { shareCode: /** @type {HTMLInputElement} */ (dialogPart('code')).value.trim() }
        : { [NAMED[kind]]: /** @type {HTMLSelectElement} */ (dialogPart('route')).value };
}

/** Closes the dialog without adding a route. */
export function closeAddDialog() {
    krtModal.close(`${ADD_DIALOG}-modal`);
}

/**
 * Asks for a source, a name and a note and adds the route.
 *
 * @param {string} missionId the mission
 * @param {MissionRoutes} routes the mission's routes, for the version of their order
 * @param {SearchedRoute | null} searched the computed route to add, null to choose a stored one
 * @param {(stored: MissionRoutes) => void} onDone hears of the mission's routes with the new one
 */
export function openAddDialog(missionId, { routesVersion }, searched, onDone) {
    const form = /** @type {HTMLFormElement} */ (dialogPart('form'));
    const name = /** @type {HTMLInputElement} */ (dialogPart('name'));
    const note = /** @type {HTMLTextAreaElement} */ (dialogPart('note'));
    const longest = name.maxLength;
    dialogPart('source').hidden = searched !== null;
    form.reset();
    suggestion = (searched?.title ?? '').slice(0, longest);
    name.value = suggestion;
    if (!searched) void showKind();
    dialogPart('source').onchange = (event) => {
        const { id } = /** @type {HTMLElement} */ (event.target);
        if (id === `${ADD_DIALOG}-route`) takeName();
        else void showKind();
    };
    form.onsubmit = (event) => {
        event.preventDefault();
        void krtFetch.write({
            method: 'POST',
            url: missionRoutesUrl(missionId),
            payload: {
                routesVersion,
                ...sourceOf(searched),
                name: name.value.trim(),
                note: note.value.trim() || null,
            },
            successMessage: routeText('mission.added'),
            errorMessage: routeText('mission.failed'),
            submitter: event.submitter,
            onSuccess: (stored) => {
                closeAddDialog();
                onDone(stored);
            },
        });
    };
    krtModal.open(`${ADD_DIALOG}-modal`, { focus: name });
}
