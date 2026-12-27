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

/** The page "Stoppbewertungen": the list of places or the member's own reports (REQ-TRADE-129). */

import { busyWhile } from '/js/kernel/krt-busy.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { krtTableSort } from '/js/kernel/krt-table-sort.js';
import { showKrtConfirm } from '/js/kernel/toast.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { placesOf, shownPlaces, sortValue } from '/js/traderoute/rating-objects.js';
import { placeCells, reportRows } from '/js/traderoute/rating-pages.js';
import { addressPart } from '/js/traderoute/route-address.js';
import { decimal, HOURS_PER_DAY } from '/js/traderoute/route-format.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { showPlaceSymbols } from '/js/traderoute/route-place-symbols.js';
import {
    RATINGS,
    readOwnReports,
    readPlaceChoices,
    readRatings,
} from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RatedPlace, StopRatings } from '/js/traderoute/rating-objects.js' */

/**
 * Finds a part of the page.
 *
 * @param {string} id its id
 * @returns {HTMLElement} the part, which the page's template provides
 */
function ratingPart(id) {
    return /** @type {HTMLElement} */ (document.getElementById(id));
}

/** The toggled star systems and kinds, each empty for all. */
const wanted = {
    systems: /** @type {Set<string>} */ (new Set()),
    kinds: /** @type {Set<string>} */ (new Set()),
};

/** What the lists show. */
let data = /** @type {Awaited<ReturnType<typeof readAll>> | null} */ (null);

/** @returns the places, the aggregates and the member's reports */
async function readAll() {
    const [choices, ratings, reports] = await Promise.all([
        readPlaceChoices(),
        readRatings(),
        readOwnReports(),
    ]);
    return { systems: choices.systems, places: placesOf(choices.terminals), ratings, reports };
}

const table = /** @type {HTMLTableElement | null} */ (document.getElementById('rating-places'));

const sorter = table
    ? krtTableSort.attach(table, {
          initial: { key: 'place', dir: 'asc' },
          valueOf: (row, key) => {
              const place = data?.places.find((one) => one.key === row.dataset.place);
              return place && data ? sortValue(place, key, data.ratings) : null;
          },
      })
    : null;

/** Draws the toggles of the star systems. */
function renderSystems() {
    patchHtml(
        ratingPart('rating-systems'),
        krtHtml`${(data?.systems ?? []).map(
            ({ id = '', name }) =>
                krtHtml`<button type="button" class="krt-toggle" aria-pressed="${wanted.systems.has(id)}" data-rating-system="${id}">${name}</button>`,
        )}`,
    );
}

/**
 * The row of each place, which every drawing keeps with its map symbol.
 *
 * @type {Map<string, HTMLTableRowElement>}
 */
const placeRows = new Map();

/**
 * Draws the row of a place.
 *
 * @param {RatedPlace} place the place
 * @param {StopRatings} ratings the aggregates
 * @returns {HTMLTableRowElement} its row
 */
function placeRow(place, ratings) {
    const { key } = place;
    const row = placeRows.get(key) ?? document.createElement('tr');
    placeRows.set(key, row);
    Object.assign(row.dataset, { place: key, testid: 'rated-place' });
    patchHtml(row, placeCells(place, ratings));
    return row;
}

/** Draws the places the toggles leave. Moving a row takes the focus away from it, so it gets it back. */
function renderPlaces() {
    if (!data || !table) return;
    const { ratings } = data;
    const places = shownPlaces(data.places, wanted);
    const [rows] = table.tBodies;
    const held = /** @type {HTMLElement | null} */ (document.activeElement);
    rows.replaceChildren(...places.map((place) => placeRow(place, ratings)));
    sorter?.apply();
    showPlaceSymbols(rows);
    if (rows.contains(held)) held?.focus();
    ratingPart('rating-empty').hidden = places.length > 0;
}

/** Draws the member's own reports. */
function renderReports() {
    const list = document.getElementById('rating-reports');
    if (!data || !list) return;
    patchHtml(/** @type {HTMLElement} */ (list.querySelector('tbody')), reportRows(data.reports));
    showPlaceSymbols(list);
    list.hidden = data.reports.length === 0;
    ratingPart('rating-none').hidden = data.reports.length > 0;
}

/** Counts the reads, so that an older answer cannot replace a newer one. */
let turn = 0;

/** Reads and draws the page, or offers to try again. */
async function start() {
    const lost = ratingPart('rating-lost');
    turn += 1;
    const asked = turn;
    /** @type {typeof data} */
    let read;
    try {
        read = await busyWhile(ratingPart('rating-content'), readAll);
    } catch (_ignored) {
        if (asked !== turn) return;
        lost.hidden = false;
        ratingPart('rating-loading').hidden = true;
        return;
    }
    if (asked !== turn) return;
    data = read;
    ratingPart('rating-loading').hidden = true;
    lost.hidden = true;
    render();
}

/** Draws what was read last, after a press on the page ended. */
const render = heldDraw(ratingPart('rating-content'), () => {
    if (!data) return;
    ratingPart('rating-content').hidden = false;
    ratingPart('rating-count-places').textContent = String(data.places.length);
    ratingPart('rating-count-mine').textContent = String(data.reports.length);
    krtHtml.set(
        ratingPart('rating-rules'),
        krtHtml`${data.ratings.rules.map(
            ({ scale, halfLifeHours = 0 }) =>
                krtHtml`<li>${routeText('rating.rule', routeText(`scale.${scale}`), decimal(halfLifeHours / HOURS_PER_DAY, 1))}</li>`,
        )}<li>${routeText('rating.minimum', data.ratings.minimumMembers, data.ratings.distributionMembers)}</li>`,
    );
    if (table) renderSystems();
    renderPlaces();
    renderReports();
});

/**
 * Switches a toggle.
 *
 * @param {HTMLElement} button the toggle
 * @param {Set<string>} chosen what is chosen
 * @param {string} value what it stands for
 */
function toggle(button, chosen, value) {
    if (!chosen.delete(value)) chosen.add(value);
    button.setAttribute('aria-pressed', String(chosen.has(value)));
    renderPlaces();
}

/**
 * Asks whether to delete a report and does so.
 *
 * @param {string} id the report
 */
async function deleteReport(id) {
    const sure = await showKrtConfirm(
        routeText('mine.delete.title'),
        routeText('mine.delete.text'),
        routeText('delete'),
    );
    if (!sure) return;
    await routeFetch.write({
        method: 'DELETE',
        url: `${RATINGS}/mine/${addressPart(id)}`,
        successMessage: routeText('mine.deleted'),
        errorMessage: routeText('mine.delete.failed'),
        submitter: false,
        onSuccess: start,
        reread: async () =>
            (await readOwnReports()).some((report) => report.id === id) ? null : {},
    });
}

ratingPart('rating-content').addEventListener('click', (event) => {
    const button = /** @type {Element} */ (event.target).closest('button');
    const { ratingSystem, ratingKind, ratingDelete } = button?.dataset ?? {};
    if (button && ratingSystem) toggle(button, wanted.systems, ratingSystem);
    if (button && ratingKind) toggle(button, wanted.kinds, ratingKind);
    if (ratingDelete) deleteReport(ratingDelete);
});
ratingPart('rating-lost-retry').addEventListener('click', start);
hearRoutes(ratingPart('rating-page').dataset.liveSyncTopic, {
    onOwn: (sections) => {
        if (sections.includes('reports')) start();
    },
    onResync: start,
    onData: start,
});
start();
