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

/** Draws what members say about places, terminals and commodities (REQ-TRADE-124 to REQ-TRADE-127). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { decimal } from '/js/traderoute/route-format.js';
import { marker } from '/js/traderoute/route-markers.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { OwnReport, RatingAggregate, RatingScale } from '/js/traderoute/rating-objects.js' */

const MILLIS_PER_DAY = 86_400_000;

/** The height of the bar whose width is a hundred percent. */
const BAR_HEIGHT = 6;

/**
 * Names a value of a scale.
 *
 * @param {RatingScale | undefined} scale the scale
 * @param {number | undefined} value the value
 * @returns {string} what it means
 */
export function stepName(scale, value) {
    return routeText(`scale.${scale}.${value}`);
}

/**
 * Writes an age in whole days, so a visit's time cannot be read off it (REQ-TRADE-118).
 *
 * @param {number} days the calendar days since then
 * @returns {string} the age
 */
function daysAgo(days) {
    return days === 0 ? routeText('rating.today') : countText('rating.age', days);
}

/**
 * Writes the members and the age of an aggregate.
 *
 * @param {RatingAggregate} rating the aggregate
 * @returns {string} how many members reported and how old the newest report is
 */
function basisOf({ members = 0, ageDays = 0 }) {
    return `${countText('rating.members', members)}, ${daysAgo(ageDays)}`;
}

/**
 * Writes the value of an aggregate.
 *
 * @param {RatingAggregate} rating the aggregate
 * @returns {string} the mean with one decimal, or the reliability in percent
 */
function valueOf({ object, value = 0 }) {
    return object?.scale === 'AVAILABILITY' ? `${decimal(value)} %` : decimal(value, 1);
}

/**
 * Renders a member rating in one line.
 *
 * @param {'danger' | 'bugs'} scale what is rated
 * @param {RatingAggregate | null | undefined} rating the aggregate
 * @returns {KrtHtml} the mean with its members, or that there is no report
 */
export function rated(scale, rating) {
    const name = routeText(`rating.${scale}`);
    if (!rating) {
        return krtHtml`<span class="text-muted">${name}: ${routeText('rating.none')}</span>`;
    }
    return krtHtml`<span>${name}: ${aggregateText(rating)}</span>`;
}

/**
 * Renders the value of an aggregate with what it stands on.
 *
 * @param {RatingAggregate} rating the aggregate
 * @returns {KrtHtml} the value, the members, the age and whether the reports are few
 */
export function aggregateText(rating) {
    return krtHtml`<strong>${valueOf(rating)}</strong> <span class="text-muted">(${basisOf(rating)})</span>${
        rating.conclusive ? '' : krtHtml` ${marker('fewReports')}`
    }`;
}

/**
 * Renders the shares of the values as one bar each.
 *
 * @param {RatingAggregate} rating the aggregate
 * @returns {KrtHtml} the bars with the name and the percentage of each value
 */
export function distribution({ object, distribution: shares = [] }) {
    return krtHtml`<ul class="rating-shares">${shares.map(
        ({ value, percent = 0 }) =>
            krtHtml`<li><span>${stepName(object?.scale, value)}</span><progress max="100" value="${percent}" aria-hidden="true"></progress><span>${`${decimal(percent)} %`}</span></li>`,
    )}</ul>`;
}

/**
 * Renders the shares of an availability as one stacked bar.
 *
 * @param {RatingAggregate} rating the aggregate
 * @returns {KrtHtml} the bar and the shares as text
 */
export function stackedBar({ object, distribution: shares = [] }) {
    let from = 0;
    const parts = shares.map(({ value, percent = 0 }) => {
        const start = from;
        from += percent;
        return krtHtml`<rect class="rating-stack__part" data-value="${value}" x="${start}" y="0" width="${percent}" height="${BAR_HEIGHT}"></rect>`;
    });
    const texts = shares
        .filter(({ percent = 0 }) => percent > 0)
        .map(({ value, percent = 0 }) => `${stepName(object?.scale, value)} ${decimal(percent)} %`);
    return krtHtml`<svg class="rating-stack" viewBox="0 0 100 ${BAR_HEIGHT}" preserveAspectRatio="none" aria-hidden="true">${parts}</svg><p class="form-hint">${texts.join(' · ')}</p>`;
}

/**
 * Renders the member's own newest report.
 *
 * @param {OwnReport | null} report the report
 * @param {string} [name] what it rates, left out where that is clear
 * @param {number} [now] the current time in milliseconds
 * @returns {KrtHtml | null} the label with its value and age, or null without a report
 */
export function ownReport(report, name = '', now = Date.now()) {
    if (!report) return null;
    const day = (/** @type {number} */ millis) => Math.floor(millis / MILLIS_PER_DAY);
    const days = Math.max(0, day(now) - day(Date.parse(report.reportedAt ?? '')));
    return krtHtml`<p class="rating-own">${marker('own')} ${name && `${name}: `}${stepName(report.object?.scale, report.value)} <span class="text-muted">${daysAgo(days)}</span></p>`;
}
