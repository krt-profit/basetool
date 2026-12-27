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
import { KnownRoutes } from '/js/traderoute/known-routes.js';
import { missionList } from '/js/traderoute/mission-list.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { openOwnDialog } from '/js/traderoute/own-dialog.js';
import { missionRoutesUrl } from '/js/traderoute/route-address.js';
import { listedContent } from '/js/traderoute/route-content.js';
import { storeRoute } from '/js/traderoute/route-storing.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { ListedContent, SentContent, StorableRoute } from '/js/traderoute/route-content.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */

/**
 * A computed route with the units it is computed for.
 *
 * @typedef {StorableRoute & { fleet: string[], title: string }} SearchedRoute
 */

/**
 * A stored route the dialog offers.
 *
 * @typedef {ListedContent & { id?: string, name?: string }} OfferedRoute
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

/** The routes the dialog offers. */
let offered = /** @type {OfferedRoute[]} */ ([]);

/**
 * Offers the routes of the chosen kind, or the field for a code.
 *
 * @param {() => boolean} isWanted whether the dialog still shows the opening that asks
 */
async function showKind(isWanted) {
    const kind = chosenKind();
    const list = /** @type {HTMLSelectElement} */ (dialogPart('route'));
    dialogPart('code-group').hidden = kind !== 'code';
    dialogPart('route-group').hidden = kind === 'code';
    if (kind === 'code') return;
    list.replaceChildren();
    offered = [];
    dialogPart('none').hidden = true;
    /** @type {OfferedRoute[]} */
    let routes;
    try {
        routes = await krtFetch.getJson(ROUTE_LISTS[kind], { key: 'mission-route-list' });
    } catch (error) {
        if (isWanted() && /** @type {Error} */ (error).name !== 'AbortError') {
            showFrontendErrorToast(routeText('mission.add.failed'));
        }
        return;
    }
    if (!isWanted() || chosenKind() !== kind) return;
    offered = routes;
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
    if (searched) return { source: searched.route, fleet: searched.fleet };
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
 * Finds what the chosen source holds.
 *
 * @param {SearchedRoute | null} searched the computed route, null for a stored one
 * @returns {SentContent | null} the content, null for a code, whose route the page never read
 */
function contentOfSource(searched) {
    if (searched) return searched.content;
    if (chosenKind() === 'code') return null;
    const { value } = /** @type {HTMLSelectElement} */ (dialogPart('route'));
    const line = offered.find(({ id }) => id === value);
    return line ? listedContent(line) : null;
}

/**
 * Asks for a source, a name and a note and adds the route, on the order of the mission's routes that
 * the member was shown.
 *
 * @param {string} missionId the mission
 * @param {MissionRoutes} routes the mission's routes as they show
 * @param {SearchedRoute | null} searched the computed route to add, null to choose a stored one
 * @param {(stored: MissionRoutes) => void} onDone hears of the mission's routes with the new one
 */
export function openAddDialog(missionId, routes, searched, onDone) {
    const form = /** @type {HTMLFormElement} */ (dialogPart('form'));
    const name = /** @type {HTMLInputElement} */ (dialogPart('name'));
    const note = /** @type {HTMLTextAreaElement} */ (dialogPart('note'));
    const longest = name.maxLength;
    const list = missionList(missionId, routes);
    const known = new KnownRoutes(list, routes.routes);
    const alone = oneAtATime();
    dialogPart('source').hidden = searched !== null;
    form.reset();
    suggestion = (searched?.title ?? '').slice(0, longest);
    name.value = suggestion;
    dialogPart('source').onchange = (event) => {
        const { id } = /** @type {HTMLElement} */ (event.target);
        if (id === `${ADD_DIALOG}-route`) takeName();
        else void showKind(dialog.isShown);
    };
    form.onsubmit = (event) => {
        event.preventDefault();
        void alone(() => {
            const label = { name: name.value.trim(), note: note.value.trim() || null };
            return storeRoute(dialog, known, {
                url: missionRoutesUrl(missionId),
                payload: { routesVersion: list.version?.(), ...sourceOf(searched), ...label },
                sent: { ...label, content: contentOfSource(searched) },
                texts: { done: 'mission.added', failed: 'mission.failed' },
                submitter: /** @type {HTMLButtonElement | null} */ (event.submitter),
                onStored: onDone,
                onFound: () => onDone(list.today()),
            });
        });
    };
    const dialog = openOwnDialog(`${ADD_DIALOG}-modal`, { focus: name });
    if (!searched) void showKind(dialog.isShown);
}
