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

/** Draws the list of places, the page of a place and the member's own reports (REQ-TRADE-129). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { mapName, mapRoom } from '/js/kernel/krt-map-symbols.js';
import {
    aggregateText,
    ownReport,
    shareBars,
    stackedBar,
    stepName,
} from '/js/traderoute/rating-markup.js';
import { bugsOf, dangerOf, objectKey, placeAddress } from '/js/traderoute/rating-objects.js';
import { decimal, time } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RatedPlace, RatingObject, RatingShare, StopRatings, TerminalChoice } from '/js/traderoute/rating-objects.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { OwnStopRating } from '/js/traderoute/route-reads.js' */

/**
 * Names where a place lies.
 *
 * @param {RatedPlace} place the place
 * @returns {string} its kind, moon or planet and star system
 */
export function whereabouts({ kind, bodyName, systemName }) {
    return [routeText(`kind.${kind}`), bodyName, systemName].filter(Boolean).join(' · ');
}

/**
 * Renders an aggregate, or that too few members reported.
 *
 * @param {StopRatings} ratings the aggregates
 * @param {RatingObject} object what they rate
 * @returns {KrtHtml} the aggregate
 */
function shownValue(ratings, object) {
    const rating = ratings.of(object);
    return rating
        ? aggregateText(rating)
        : krtHtml`<span class="text-muted">${routeText('rating.none')}</span>`;
}

/**
 * Renders how the reports on an object spread, or from how many members on that is shown.
 *
 * @param {StopRatings} ratings the aggregates
 * @param {RatingObject} object what they rate
 * @param {(object: RatingObject, shares: RatingShare[]) => KrtHtml} draw draws the shares
 * @returns {KrtHtml | null} the shares or the line in their place, or null without an aggregate
 */
function shownShares(ratings, object, draw) {
    const rating = ratings.of(object);
    if (!rating) return null;
    return rating.distribution
        ? draw(object, rating.distribution)
        : krtHtml`<p class="form-hint" data-testid="rating-no-shares">${routeText(
              'rating.noShares',
              ratings.distributionMembers,
          )}</p>`;
}

/**
 * Renders the room for the map symbol of a place.
 *
 * @param {RatedPlace} place the place
 * @returns {KrtHtml} the room, empty for a place without a map object
 */
export function symbolRoom({ name, placeId }) {
    return placeId ? mapRoom(name, placeId) : krtHtml``;
}

/**
 * Renders the cells of a place in the list.
 *
 * @param {RatedPlace} place the place
 * @param {StopRatings} ratings the aggregates
 * @returns {KrtHtml} its name, its danger and the bugs of its terminals
 */
export function placeCells(place, ratings) {
    return krtHtml`<td><span class="place-name"><a class="row-link" href="${placeAddress(
        place.terminals[0],
    )}"><span class="cell-title">${place.name}</span></a>${symbolRoom(place)}</span> <span class="cell-sub">${whereabouts(place)}</span></td><td data-label="${routeText('rating.danger')}">${
        place.placeId
            ? shownValue(ratings, dangerOf(place.placeId))
            : krtHtml`<span class="text-muted">${routeText('rating.unplaced')}</span>`
    }</td><td data-label="${routeText('rating.bugs')}"><ul class="rating-terminals">${place.terminals.map(
        ({ id = '', name }) =>
            krtHtml`<li><span>${name}</span> ${shownValue(ratings, bugsOf(id))}</li>`,
    )}</ul></td>`;
}

/**
 * Names what a report of the member rates.
 *
 * @param {OwnStopRating} report the report
 * @returns {string} the place or terminal, and for an availability the commodity with its side
 */
export function reportedObject({ object, objectName, commodityName }) {
    return [
        objectName ?? routeText('rating.unnamed'),
        ...(commodityName ? [commodityName] : []),
        ...(object?.side ? [routeText(`report.side.${object.side}`)] : []),
    ].join(' · ');
}

/**
 * Renders the rows of the member's own reports (REQ-TRADE-119).
 *
 * @param {OwnStopRating[]} reports the reports
 * @returns {KrtHtml} a row per report with the button that deletes it
 */
export function reportRows(reports) {
    return krtHtml`${reports.map((report) => {
        const { id, object, value, reportedAt, weightPercent = 0, countsUntil } = report;
        const name = reportedObject(report);
        return krtHtml`<tr data-testid="own-rating"><td><span class="cell-title">${mapName(name, object?.placeId)}</span> <span class="cell-sub">${routeText(
            `scale.${object?.scale}`,
        )}</span></td><td data-label="${routeText('mine.value')}">${stepName(
            object?.scale,
            value,
        )}</td><td data-label="${routeText('mine.when')}">${time(reportedAt)}</td><td class="num" data-label="${routeText(
            'mine.weight',
        )}">${`${decimal(weightPercent)} %`}</td><td data-label="${routeText('mine.until')}">${time(
            countsUntil,
        )}</td><td class="cell-actions"><button type="button" class="btn btn-ghost btn-xs" data-rating-delete="${id}" aria-label="${routeText(
            'mine.delete',
            name,
        )}">${routeText('delete')}</button></td></tr>`;
    })}`;
}

/**
 * What the page of a place is drawn from.
 *
 * @typedef {object} PlaceView
 * @property {StopRatings} ratings the aggregates and the member's own reports
 * @property {RouteChoices} choices names the commodities
 * @property {boolean} admin whether the member may reset ratings
 */

/**
 * Renders the button that resets an object, for admins (REQ-TRADE-120).
 *
 * @param {RatingObject} object the object
 * @param {string} name its name
 * @param {boolean} admin whether the member may reset it
 * @returns {KrtHtml | null} the button
 */
function resetButton(object, name, admin) {
    if (!admin) return null;
    return krtHtml`<button type="button" class="btn btn-ghost btn-xs" data-rating-reset="${objectKey(object)}" data-name="${name}" aria-label="${routeText(
        'reset.of',
        name,
    )}">${routeText('reset')}</button>`;
}

/**
 * Renders an object with its aggregate, its shares and the member's last report.
 *
 * @param {RatingObject} object the object
 * @param {string} name its name
 * @param {PlaceView} view what it is drawn from
 * @returns {KrtHtml} the block, one element whatever it shows
 */
function ratedObject(object, name, { ratings, admin }) {
    const rating = ratings.of(object);
    return krtHtml`<div class="rating-object"><p class="rating-value">${shownValue(ratings, object)} ${
        rating ? resetButton(object, name, admin) : null
    }</p>${shownShares(ratings, object, shareBars)}${ownReport(ratings.ownOf(object))}</div>`;
}

/**
 * Renders what is known about the availability of a terminal's commodities. The lines that carry a
 * value or a report of the member stand first; the fold keeps the others.
 *
 * @param {string} terminalId the terminal
 * @param {PlaceView} view what it is drawn from
 * @returns {KrtHtml} a line per commodity side the terminal trades
 */
function availabilities(terminalId, view) {
    const { ratings, choices } = view;
    const lines = ratings
        .tradedAt(terminalId)
        .map((object) => ({ object, name: commoditySide(object, choices) }))
        .sort((left, right) => left.name.localeCompare(right.name));
    if (lines.length === 0) {
        return krtHtml`<p class="text-muted">${routeText('rating.noGoods')}</p>`;
    }
    const reported = lines.filter(({ object }) => ratings.of(object) || ratings.ownOf(object));
    const others = lines.filter((line) => !reported.includes(line));
    return krtHtml`<div class="rating-object">${
        reported.length > 0
            ? goodsList(reported, view)
            : krtHtml`<p class="text-muted" data-testid="rating-few">${routeText('rating.none')}</p>`
    }</div>${
        others.length > 0
            ? krtHtml`<details class="route-group" data-testid="rating-fold"><summary><span class="route-group__name">${routeText(
                  'rating.allGoods',
                  lines.length,
              )}</span></summary>${goodsList(others, view)}</details>`
            : null
    }`;
}

/**
 * Renders lines of commodity sides.
 *
 * @param {{ object: RatingObject, name: string }[]} lines the commodity sides with their names
 * @param {PlaceView} view what they are drawn from
 * @returns {KrtHtml} the list
 */
function goodsList(lines, { ratings, admin }) {
    return krtHtml`<ul class="rating-goods">${lines.map(({ object, name }) => {
        const rating = ratings.of(object);
        return krtHtml`<li class="card card--inset"><p class="rating-value"><strong>${name}</strong> ${shownValue(
            ratings,
            object,
        )} <button type="button" class="btn btn-ghost btn-xs" data-rating-report="${objectKey(object)}" aria-label="${routeText(
            'report.of',
            name,
        )}">${routeText('report')}</button>${rating ? resetButton(object, name, admin) : null}</p>${shownShares(ratings, object, stackedBar)}${ownReport(ratings.ownOf(object))}</li>`;
    })}</ul>`;
}

/**
 * Names a commodity with the side of its terminal.
 *
 * @param {RatingObject} object the commodity side
 * @param {RouteChoices} choices names the commodity
 * @returns {string} the name
 */
export function commoditySide({ commodityId, side }, choices) {
    const name = choices.commodity(commodityId)?.name ?? routeText('chip.gone');
    return `${name} · ${routeText(`report.side.${side}`)}`;
}

/**
 * Renders the card of a terminal.
 *
 * @param {TerminalChoice} terminal the terminal
 * @param {PlaceView} view what it is drawn from
 * @returns {KrtHtml} its bugs and the availability of its commodities
 */
function terminalCard({ id = '', name = '' }, view) {
    const bugs = bugsOf(id);
    return krtHtml`<section class="card rating-card" data-testid="rated-terminal"><div class="card-head"><h2 class="card-title">${name}</h2><div class="route-actions"><button type="button" class="btn btn-outline" data-rating-report="${objectKey(bugs)}" aria-label="${routeText(
        'report.bugs.of',
        name,
    )}">${routeText('report.bugs.title')}</button>${
        view.ratings.tradedAt(id).length > 0
            ? krtHtml`<button type="button" class="btn btn-outline" data-rating-goods="${id}" aria-label="${routeText(
                  'report.goods.of',
                  name,
              )}">${routeText('report.goods.title')}</button>`
            : null
    }</div></div><h3 class="section-title">${routeText('rating.bugs')}</h3>${ratedObject(
        bugs,
        `${name} · ${routeText('rating.bugs')}`,
        view,
    )}<h3 class="section-title">${routeText('scale.AVAILABILITY')}</h3>${availabilities(id, view)}</section>`;
}

/**
 * Renders the cards of a place: its danger and one card per commodity terminal.
 *
 * @param {RatedPlace} place the place
 * @param {PlaceView} view what they are drawn from
 * @returns {KrtHtml} the cards
 */
export function placeCards(place, view) {
    const danger = place.placeId ? dangerOf(place.placeId) : null;
    return krtHtml`<section class="card rating-card" data-testid="rated-danger"><div class="card-head"><h2 class="card-title">${routeText(
        'place.danger',
    )}</h2>${
        danger
            ? krtHtml`<button type="button" class="btn btn-outline" data-rating-report="${objectKey(danger)}">${routeText('report.danger.title')}</button>`
            : null
    }</div>${
        danger
            ? ratedObject(danger, `${place.name} · ${routeText('rating.danger')}`, view)
            : krtHtml`<p class="text-muted">${routeText('place.unplaced')}</p>`
    }</section>${place.terminals.map((terminal) => terminalCard(terminal, view))}`;
}

/**
 * Renders the facts of a place.
 *
 * @param {RatedPlace} place the place
 * @returns {KrtHtml} where it lies, whether it is an armistice zone and whether it is monitored
 */
export function placeFacts(place) {
    const known = (/** @type {boolean | null} */ fact) =>
        routeText(fact === null ? 'fact.unknown' : fact ? 'fact.yes' : 'fact.no');
    return krtHtml`<span>${whereabouts(place)}</span><span>${routeText('armistice')}: ${known(
        place.armistice,
    )}</span><span>${routeText('monitored')}: ${known(place.monitored)}</span>`;
}
