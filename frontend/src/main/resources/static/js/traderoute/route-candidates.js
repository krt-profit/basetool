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

/** The list of terminals a further stop can be added at (REQ-TRADE-053 to REQ-TRADE-055). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { availabilityText } from '/js/traderoute/rating-markup.js';
import { cautiousFirst, isCautious } from '/js/traderoute/route-cautious.js';
import {
    daysSince,
    decimal,
    duration,
    estimatedDuration,
    estimatedMoney,
    estimatedRate,
    money,
    signed,
} from '/js/traderoute/route-format.js';
import { label, marker } from '/js/traderoute/route-markers.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/** @typedef {ApiDto<'TradeRouteCandidate'>} Candidate */
/** @typedef {ApiDto<'TradeRouteCandidates'>} Candidates */
/** @typedef {ApiDto<'TradeRouteChangeLine'>} ChangeLine */
/** @typedef {ApiDto<'RouteRequest'>['objective']} Objective */
/** @typedef {'upToHere' | 'withOnwardFlight'} RankKey */

/**
 * How a list is drawn.
 *
 * @typedef {object} CandidateView
 * @property {RankKey} key which of the two rankings shows
 * @property {RouteChoices} choices the choices
 * @property {Pick<RouteDraft, 'objective'>} request the working request
 * @property {Set<string>} taken the terminals on the route already
 * @property {string} verb the text of the button that takes a terminal
 * @property {boolean} holding whether the earlier cargo stays
 * @property {string | null} target the end terminal the stop comes right before, null for none
 */

const SECONDS_PER_HOUR = 3_600;

/** Below this percentage the availability of a commodity is marked. */
const DOUBTFUL_AVAILABILITY = 75;

/**
 * Finds the value a candidate ranks by.
 *
 * @param {Candidate} candidate the candidate
 * @param {RankKey} key which of the two rankings shows
 * @param {Objective} objective what the route is searched for
 * @returns {{ value: number | null, expected: number | null, unit: 'perHour' | 'profit' }} the
 *     cautious value it ranks by and the expected one, null when a duration is unknown
 */
export function rankValue({ figures = {}, onward }, key, objective) {
    const further = key === 'withOnwardFlight' ? onward : null;
    const unit = objective === 'MAX_PROFIT' ? 'profit' : 'perHour';
    const known = typeof figures.seconds === 'number' && typeof further?.seconds === 'number';
    const seconds = (figures.seconds ?? 0) + (further?.seconds ?? 0);
    const worth = (
        /** @type {ApiDto<'CautiousEarnings'>} */ { profit = 0, profitPerHour },
        /** @type {number | undefined} */ added = 0,
    ) => {
        if (unit === 'profit') return profit + added;
        if (!further) return profitPerHour ?? null;
        return known && seconds > 0 ? ((profit + added) * SECONDS_PER_HOUR) / seconds : null;
    };
    return {
        value: worth(figures.cautious ?? figures, further?.cautiousProfit ?? further?.profit),
        expected: worth(figures, further?.profit),
        unit,
    };
}

/**
 * Lists the commodities of changed lines.
 *
 * @param {ChangeLine[]} lines the lines
 * @returns {string} the commodities with their amounts
 */
function cargoOf(lines) {
    return lines
        .map(({ commodityName, scuAfter = 0 }) => `${commodityName} ${decimal(scuAfter)} SCU`)
        .join(', ');
}

/**
 * Renders why a candidate is worth what it is.
 *
 * @param {Candidate} candidate the candidate
 * @param {CandidateView} view how the list is drawn
 * @returns {KrtHtml} the reasons, folded
 */
function reasons({ stop, onward, movedSales = [], addedPurchases = [], changedLines = 0 }, view) {
    const { key, holding, target } = view;
    const sales = (stop?.trades ?? []).filter(({ side }) => side === 'SALE');
    const purchases = (stop?.trades ?? []).filter(({ side }) => side === 'PURCHASE');
    const line = (/** @type {ApiDto<'TradeRouteTrade'>} */ trade) =>
        krtHtml`<li>${trade.commodityName} · ${decimal(trade.scu ?? 0)} SCU · ${decimal(
            trade.price ?? 0,
            2,
        )} aUEC/SCU · ${money((trade.scu ?? 0) * (trade.price ?? 0))}${
            trade.side === 'SALE' && typeof trade.offeredScu !== 'number'
                ? krtHtml` ${marker('demandUnknown')}`
                : ''
        } ${availabilityText(trade.availability)}</li>`;
    const effect = holding
        ? [
              movedSales.length > 0 && routeText('candidate.moved', cargoOf(movedSales)),
              addedPurchases.length > 0 && routeText('candidate.added', cargoOf(addedPurchases)),
          ].filter(Boolean)
        : changedLines > 0
          ? [countText('candidate.changes', changedLines)]
          : [];
    return krtHtml`<details class="route-group route-candidate__reasons"><summary><span class="route-group__name">${routeText('candidate.reasons')}</span></summary>
        ${sales.length > 0 ? krtHtml`<h5>${routeText('candidate.sells')}</h5><ul>${sales.map(line)}</ul>` : ''}
        ${purchases.length > 0 ? krtHtml`<h5>${target ? routeText('candidate.buysFor', target) : routeText('candidate.buys')}</h5><ul>${purchases.map(line)}</ul>` : ''}
        ${
            key === 'withOnwardFlight' && onward
                ? krtHtml`<h5>${routeText('candidate.estimate')}</h5><p>${(onward.cargo ?? [])
                      .map(({ commodityName, scu = 0 }) => `${commodityName} ${decimal(scu)} SCU`)
                      .join(', ')} → ${onward.terminalName} · ${cautiousFirst(
                      onward.profit,
                      onward.cautiousProfit,
                  )} · ${estimatedDuration(
                      onward.seconds,
                  )}</p><p class="form-hint">${routeText('candidate.estimate.hint')}</p>`
                : ''
        }
        ${effect.map((text) => krtHtml`<p>${text}</p>`)}
    </details>`;
}

/**
 * Renders how far the prices and amounts of a candidate can be trusted.
 *
 * @param {Candidate} candidate the candidate
 * @returns {KrtHtml[]} the marks
 */
function trustMarks({ stop, pricesExpired }) {
    const trades = stop?.trades ?? [];
    const outdated = trades
        .filter(({ age }) => age === 'STALE')
        .map(({ reportedAt = '' }) => daysSince(reportedAt));
    return [
        ...(pricesExpired ? [marker('expired')] : []),
        ...(outdated.length > 0
            ? [label(countText('marker.staleDays', Math.max(...outdated)), 'warning')]
            : []),
        ...trades.flatMap(({ availability, commodityName = '' }) => {
            const percent = Math.round(availability?.value ?? 0);
            if (!availability || percent >= DOUBTFUL_AVAILABILITY) return [];
            return [label(routeText('marker.availability', percent, commodityName), 'warning')];
        }),
    ];
}

/**
 * Renders a candidate.
 *
 * @param {Candidate} candidate the candidate
 * @param {Candidates} found the answer it belongs to
 * @param {CandidateView} view how the list is drawn
 * @param {boolean} forced whether it stands in the block of the missing forced terminals
 * @returns {KrtHtml} its line
 */
function candidateLine(candidate, { now }, view, forced) {
    const { key, request, taken, verb } = view;
    const {
        stop = {},
        rank,
        figures = {},
        onward,
        overTimeLimit,
        reachesMinimumProfit,
    } = candidate;
    const { terminalId = '', terminalName, locationKind, bodyName, starSystemName } = stop;
    const { value, expected, unit } = rankValue(
        candidate,
        key,
        request.objective ?? 'PROFIT_PER_HOUR',
    );
    const careful = isCautious(expected, value);
    const write =
        unit === 'perHour' ? estimatedRate : key === 'withOnwardFlight' ? estimatedMoney : money;
    const onRoute = taken.has(terminalId);
    const rating = (/** @type {'danger' | 'bugs'} */ scale) => {
        const mean = stop[scale]?.value;
        return krtHtml`${routeText(`rating.${scale}`)} ${
            mean === undefined
                ? krtHtml`<span aria-hidden="true">?</span><span class="visually-hidden">${routeText('rating.none')}</span>`
                : decimal(mean, 1)
        }`;
    };
    const gains = [
        careful && routeText('expected', write(expected)),
        typeof now?.profit === 'number' &&
            signed((figures.profit ?? 0) - now.profit, (by) => money(by)),
        typeof now?.seconds === 'number' &&
            typeof figures.seconds === 'number' &&
            signed(figures.seconds - now.seconds, (by) => duration(by)),
        unit === 'perHour' ? money(figures.profit) : estimatedRate(figures.profitPerHour),
        rating('danger'),
        rating('bugs'),
    ].filter(Boolean);
    return krtHtml`<li class="route-candidate${forced ? ' route-candidate--forced' : ''}">
        <span class="route-candidate__rank">${forced ? '◆' : (rank ?? '–')}</span>
        <div class="route-candidate__what"><strong>${terminalName}</strong> <span class="text-muted">${[
            routeText(`kind.${locationKind}`),
            bodyName,
            starSystemName,
        ]
            .filter(Boolean)
            .join(' · ')}</span>
        <div class="route-marks">${forced ? marker('forced') : ''}${(stop.violations ?? []).map(
            (violation) =>
                label(routeText('marker.violates', routeText(`violation.${violation}`)), 'warning'),
        )}${overTimeLimit ? label(routeText('candidate.overTime'), 'warning') : ''}${
            reachesMinimumProfit ? label(routeText('candidate.reachesMinimum'), 'success') : ''
        }${trustMarks(candidate)}</div>
        ${
            key === 'withOnwardFlight'
                ? krtHtml`<p class="text-muted">${
                      onward
                          ? routeText(
                                'candidate.onward',
                                cautiousFirst(onward.profit, onward.cautiousProfit, estimatedMoney),
                                onward.placeName ?? onward.terminalName ?? '',
                            )
                          : routeText('candidate.onward.none')
                  }</p>`
                : ''
        }</div>
        <div class="route-candidate__figures"><strong${careful && Number(value) < 0 ? krtHtml` class="text-warning"` : ''}>${
            careful ? routeText('cautious', write(value)) : write(value)
        }</strong> <span>${gains.map(
            (gain, position) => krtHtml`${position > 0 ? ' · ' : ''}${gain}`,
        )}</span></div>
        <button type="button" class="btn btn-outline" data-route-take="${terminalId}" aria-label="${routeText(onRoute ? 'candidate.taken' : verb)}: ${terminalName}"${
            onRoute ? krtHtml` disabled title="${routeText('candidate.taken')}"` : ''
        }>${routeText(onRoute ? 'candidate.taken' : verb)}</button>
        ${reasons(candidate, view)}
    </li>`;
}

/**
 * Renders the candidates of an answer.
 *
 * @param {Candidates} found the answer
 * @param {CandidateView} view how the list is drawn
 * @returns {KrtHtml} the missing forced terminals, then the ranking
 */
export function candidateList(found, view) {
    const ranked =
        (view.key === 'withOnwardFlight' ? found.withOnwardFlight : found.upToHere) ?? [];
    const forced = found.forced ?? [];
    const lines = (/** @type {Candidate[]} */ candidates, /** @type {boolean} */ first) =>
        krtHtml`<ol class="route-candidates">${candidates.map((candidate) =>
            candidateLine(candidate, found, view, first),
        )}</ol>`;
    return krtHtml`${
        forced.length > 0
            ? krtHtml`<h4>${routeText('candidate.forced')}</h4>${lines(forced, true)}`
            : ''
    }<h4>${routeText('candidate.ranked')}</h4>${
        ranked.length > 0
            ? lines(ranked, false)
            : krtHtml`<p class="form-hint">${routeText('candidate.none')}</p>`
    }`;
}
