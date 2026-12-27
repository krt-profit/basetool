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

/** The page of a place with its danger, its terminals and what the member reports (REQ-TRADE-129). */

import { applyWidths } from '/js/kernel/inline-style-apply.js';
import { busyWhile } from '/js/kernel/krt-busy.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { showFrontendSuccessToast, showKrtConfirm } from '/js/kernel/toast.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { bugsOf, dangerOf, objectKey, placesOf } from '/js/traderoute/rating-objects.js';
import { commoditySide, placeCards, placeFacts, symbolRoom } from '/js/traderoute/rating-pages.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { showPlaceSymbols } from '/js/traderoute/route-place-symbols.js';
import { RATINGS, readPlaceChoices, readRatings } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RatedPlace, RatingObject, StopRatings } from '/js/traderoute/rating-objects.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/**
 * Finds a part of the page.
 *
 * @param {string} name its name
 * @returns {HTMLElement} the part, which the page's template provides
 */
function placePart(name) {
    return /** @type {HTMLElement} */ (document.getElementById(`rating-${name}`));
}

const page = placePart('page');

/** What the page shows, once it was read. */
let shown =
    /** @type {{ place: RatedPlace, choices: RouteChoices, ratings: StopRatings } | null} */ (null);

/** Counts the reads, so that an older answer cannot replace a newer one. */
let turn = 0;

/** The object the member just reported on, whose line takes the focus with the next drawing. */
let reported = /** @type {string | null} */ (null);

/**
 * Finds the buttons of an object, the one that has the focus first.
 *
 * @param {HTMLElement} cards the cards
 * @returns {string[]} selectors; none while no object's button has the focus
 */
function focusedButtons(cards) {
    const button = /** @type {HTMLElement | null} */ (document.activeElement);
    if (!button || !cards.contains(button)) return [];
    const { ratingReport, ratingReset } = button.dataset;
    if (ratingReset) return [`[data-rating-reset="${ratingReset}"]`, reportButton(ratingReset)];
    return ratingReport ? [reportButton(ratingReport)] : [];
}

/**
 * Names the button that reports on an object.
 *
 * @param {string} key the name of the object
 * @returns {string} its selector
 */
function reportButton(key) {
    return `[data-rating-report="${key}"]`;
}

/**
 * Keeps the focus at an object whose line may have moved. In a closed fold its summary stands for
 * the line.
 *
 * @param {HTMLElement} cards the drawn cards
 * @param {string[]} buttons the selectors of the object's buttons, the wanted one first
 */
function keepFocus(cards, buttons) {
    const target = buttons.map((button) => cards.querySelector(button)).find(Boolean);
    const summary = target?.closest('details:not([open])')?.querySelector('summary');
    const next = /** @type {HTMLElement | null | undefined} */ (summary ?? target);
    if (next !== document.activeElement) next?.focus();
}

/** Reads the place and draws it, or says that there is none or that reading failed. */
async function readPlace() {
    const lost = placePart('lost');
    turn += 1;
    const asked = turn;
    try {
        const choices = await readPlaceChoices();
        if (asked !== turn) return;
        const place = placesOf(choices.terminals).find(({ key }) => key === page.dataset.place);
        placePart('unknown').hidden = place !== undefined;
        placePart('content').hidden = place === undefined;
        if (place) {
            const ratings = await readRatings(place.terminals.map(({ id = '' }) => id));
            if (asked !== turn) return;
            shown = { place, choices, ratings };
            render();
        }
        lost.hidden = true;
    } catch (_ignored) {
        if (asked !== turn) return;
        reported = null;
        lost.hidden = false;
    } finally {
        if (asked === turn) placePart('loading').hidden = true;
    }
}

/** @returns {Promise<void>} settles once the newest state of the place shows or could not be read */
const start = () => busyWhile(placePart('cards'), readPlace);

/** Draws the place, after a press on its cards ended. */
const render = heldDraw(placePart('cards'), () => {
    if (!shown) return;
    const { place, choices, ratings } = shown;
    placePart('title').textContent = place.name;
    patchHtml(placePart('symbol'), symbolRoom(place));
    showPlaceSymbols(placePart('symbol'));
    patchHtml(placePart('facts'), placeFacts(place));
    const cards = placePart('cards');
    const buttons = reported ? [reportButton(reported)] : focusedButtons(cards);
    reported = null;
    patchHtml(cards, placeCards(place, { choices, ratings, admin: page.dataset.admin === 'true' }));
    applyWidths(cards);
    keepFocus(cards, buttons);
});

/**
 * Finds what a button names.
 *
 * @param {string} key the name of the object
 * @returns {RatingObject | undefined} the object
 */
function objectAt(key) {
    if (!shown) return undefined;
    const { place, ratings } = shown;
    const { placeId, terminals } = place;
    /** @type {RatingObject[]} */
    const own = [
        ...(placeId ? [dangerOf(placeId)] : []),
        ...terminals.map(({ id = '' }) => bugsOf(id)),
    ];
    return [...own, ...ratings.reportable].find((object) => objectKey(object) === key);
}

/**
 * Asks about one object.
 *
 * @param {RatingObject} object the object
 */
function report(object) {
    if (!shown) return;
    const { place, choices } = shown;
    const names = {
        DANGER: () => place.name,
        BUGS: () => choices.terminal(object.terminalId)?.name ?? '',
        AVAILABILITY: () => commoditySide(object, choices),
    };
    const { scale = 'BUGS' } = object;
    openReportDialog(
        routeText(`report.title.${scale}`),
        [{ title: names[scale](), objects: [object] }],
        () => {
            reported = objectKey(object);
            start();
        },
    );
}

/**
 * Asks about the availability of a commodity the member picks.
 *
 * @param {string} terminalId the terminal
 */
function reportGoods(terminalId) {
    if (!shown) return;
    const { choices, ratings } = shown;
    const nameOf = (/** @type {RatingObject} */ object) => commoditySide(object, choices);
    const objects = ratings
        .tradedAt(terminalId)
        .toSorted((left, right) => nameOf(left).localeCompare(nameOf(right)));
    openReportDialog(
        routeText('report.title.AVAILABILITY'),
        [{ title: routeText('report.commodity'), objects, nameOf }],
        start,
    );
}

/**
 * Asks whether to reset an object and does so (REQ-TRADE-120).
 *
 * @param {RatingObject} object the object
 * @param {string} name its name
 */
async function reset(object, name) {
    const sure = await showKrtConfirm(
        routeText('reset.title'),
        routeText('reset.text', name),
        routeText('reset'),
    );
    if (!sure) return;
    await routeFetch.write({
        method: 'POST',
        url: `${RATINGS}/reset`,
        payload: object,
        errorMessage: routeText('reset.failed'),
        toast: false,
        submitter: false,
        onSuccess: () => {
            showFrontendSuccessToast(routeText('reset.done'));
            return start();
        },
        reread: async () => {
            await start();
            return null;
        },
    });
}

placePart('cards').addEventListener('click', (event) => {
    const button = /** @type {Element} */ (event.target).closest('button');
    const { ratingReport, ratingGoods, ratingReset, name = '' } = button?.dataset ?? {};
    const object = objectAt(ratingReport ?? ratingReset ?? '');
    if (ratingGoods) reportGoods(ratingGoods);
    if (object && ratingReport) report(object);
    if (object && ratingReset) reset(object, name);
});
placePart('lost-retry').addEventListener('click', start);
hearRoutes(page.dataset.liveSyncTopic, {
    onOwn: (sections) => {
        if (sections.includes('reports')) start();
    },
    onResync: start,
    onData: start,
});
start();
