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

/** The result of a route job: tabs, route card, key figures, warnings and convoy (REQ-TRADE-075). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { besideExpected, isCautious } from '/js/traderoute/route-cautious.js';
import { age, estimatedDuration, estimatedRate, money } from '/js/traderoute/route-format.js';
import { changeBlock } from '/js/traderoute/route-changes.js';
import { mapsPlace } from '/js/traderoute/route-maps.js';
import { label, marker } from '/js/traderoute/route-markers.js';
import { comparedFigures, deviationBox, refusalBox } from '/js/traderoute/route-deviations.js';
import { rangeNote } from '/js/traderoute/route-prices.js';
import { marginOf } from '/js/traderoute/route-request.js';
import { driveEstimates, shipLabel, timeline } from '/js/traderoute/route-timeline.js';
import { countText, routeText } from '/js/traderoute/route-text.js';
import { hasUnknownDemand, warningsOf } from '/js/traderoute/route-warnings.js';

/** @import { TimelineSource } from '/js/traderoute/route-timeline.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */

/**
 * An action of the shown route.
 *
 * @typedef {object} RouteButton
 * @property {string} id what the page hears when it is pressed
 * @property {string} key the name of its text
 * @property {'btn--cta' | 'btn-outline' | 'btn-ghost'} kind how it looks
 * @property {boolean} [disabled] whether it cannot be pressed now
 * @property {string} [reason] why it cannot be pressed
 */

/** The figure each objective is about. */
const FIGURE_OF = {
    PROFIT_PER_HOUR: 'perHour',
    MAX_PROFIT: 'profit',
    FASTEST: 'duration',
};

/**
 * Names a tab.
 *
 * @param {number} index the position of its route
 * @param {boolean} built whether the member builds it stop by stop
 * @returns {string} the member's own route, the best route or a numbered alternative
 */
export function tabName(index, built) {
    if (built) return routeText('tab.built');
    return index === 0 ? routeText('tab.best') : routeText('tab.other', index);
}

/**
 * Renders the tabs of the routes.
 *
 * @param {Route[]} routes the routes
 * @param {number} shown the position of the shown one
 * @param {number[]} [edited] the positions of the edited ones
 * @param {boolean} [built] whether the member builds the route stop by stop
 * @returns {KrtHtml | null} the tabs, or null for a single computed route
 */
export function routeTabs(routes, shown, edited = [], built = false) {
    if (routes.length < 2 && !built) return null;
    const compareDemand = !built && hasUnknownDemand(routes[0]);
    return krtHtml`<div class="tab-nav route-tabs" role="tablist" aria-label="${routeText('tabs')}">${routes.map(
        ({ profitPerHour, profit, cautious, seconds, stops = [] }, index) => {
            const active = index === shown;
            const forecast =
                compareDemand &&
                index > 0 &&
                stops.some(({ trades = [] }) => trades.some(({ side }) => side === 'SALE')) &&
                !hasUnknownDemand(routes[index]);
            const timed = typeof profitPerHour === 'number';
            const careful = timed
                ? besideExpected(profitPerHour, cautious?.profitPerHour, estimatedRate)
                : besideExpected(profit, cautious?.profit);
            return krtHtml`<button type="button" class="tab${active ? ' active' : ''}" role="tab" id="route-tab-${index}" aria-controls="route-card" aria-selected="${active}" tabindex="${active ? 0 : -1}" data-route-tab="${index}"><span>${tabName(
                index,
                built,
            )}</span>${edited.includes(index) && !built ? krtHtml` ${marker('edited')}` : ''} <span class="route-tabs__figures">${
                timed ? estimatedRate(profitPerHour) : money(profit)
            }${careful && krtHtml` · ${careful}`} · ${estimatedDuration(seconds)}</span> <span class="tab-count">${countText(
                'stops',
                stops.length,
            )}</span>${forecast ? krtHtml` <span class="route-tabs__forecast">${routeText('tab.forecast')}</span>` : ''}</button>`;
        },
    )}</div>`;
}

/**
 * Sums the whole starting amounts each ship needs to fund its own purchases.
 *
 * @param {ApiDto<'TradeRouteShare'> | Route} plan one ship or a route
 * @returns {number | undefined} the capital in whole aUEC when known
 */
function requiredCapital(plan) {
    const amount = typeof plan.capital === 'number' ? Math.ceil(plan.capital) : undefined;
    if (!('ships' in plan) || !plan.ships?.length) return amount;
    let total = 0;
    for (const ship of plan.ships) {
        if (typeof ship.capital !== 'number') return amount;
        total += Math.ceil(ship.capital);
    }
    return total;
}

/**
 * Renders the six key figures.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml} the tiles, the objective's accented
 */
export function keyFigures({ route, job }) {
    const { profit, profitPerHour, cautious, seconds, stops = [], roundTrip } = route;
    const { runsCovered, oldestPriceAt } = route;
    const about = FIGURE_OF[job.request?.objective ?? 'PROFIT_PER_HOUR'];
    const stale = stops.some(({ trades = [] }) => trades.some((trade) => trade.age === 'STALE'));
    const planned = job.request?.plannedRuns ?? 1;
    const capitalHint = marginOf(job.request) > 0 ? 'figure.capital.margin' : 'figure.capital.hint';
    /** @type {[string, string, string | KrtHtml][]} */
    const figures = [
        ['profit', money(profit), besideExpected(profit, cautious?.profit)],
        [
            'perHour',
            estimatedRate(profitPerHour),
            besideExpected(profitPerHour, cautious?.profitPerHour, estimatedRate),
        ],
        [
            'duration',
            estimatedDuration(seconds),
            countText('stops', stops.length) + (roundTrip ? ` · ${routeText('roundTrip')}` : ''),
        ],
        ['capital', money(requiredCapital(route)), routeText(capitalHint)],
        [
            'runs',
            typeof runsCovered === 'number' ? `~${runsCovered}×` : '–',
            countText('figure.planned', planned) +
                (hasUnknownDemand(route) ? ` · ${routeText('figure.partial')}` : ''),
        ],
        [
            'data',
            age(oldestPriceAt),
            stale ? marker('stale', routeText('figure.data.stale')) : routeText('figure.data.hint'),
        ],
    ];
    return krtHtml`<div class="route-figures">${figures.map(
        ([key, value, sub]) =>
            krtHtml`<div class="kpi-total kpi-total--inset${key === about ? ' route-figure--about' : ''}" data-figure="${key}"><div class="kpi-label">${routeText(
                `figure.${key}`,
            )}</div><div class="kpi-value">${value}</div><div class="kpi-sub">${sub}</div></div>`,
    )}</div>`;
}

/**
 * Renders what each ship needs and earns.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml | null} the table, with the total of a convoy, or null when the route names no ship
 */
function earningsTable(source) {
    const { route } = source;
    const { ships = [], profit, cautious } = route;
    if (ships.length === 0) return null;
    const convoy = ships.length > 1;
    const careful = isCautious(profit, cautious?.profit);
    const columns = [
        'capital',
        'revenue',
        'profit',
        ...(careful ? ['cautious'] : []),
        'perHour',
    ].map((key) => routeText(`figure.${key}`));
    const row = (
        /** @type {string} */ name,
        /** @type {ApiDto<'TradeRouteShare'>} */ share,
        /** @type {string} */ role,
    ) => {
        const cautiousProfit = share.cautious?.profit ?? share.profit;
        const values = [
            money(requiredCapital(share)),
            money(share.revenue),
            money(share.profit),
            ...(careful
                ? [
                      Number(cautiousProfit) < 0
                          ? krtHtml`<span class="text-warning">${money(cautiousProfit)}</span>`
                          : money(cautiousProfit),
                  ]
                : []),
            estimatedRate(share.profitPerHour),
        ];
        return krtHtml`<tr${role ? krtHtml` class="${role}"` : ''}><td>${name}</td>${values.map(
            (value, index) => krtHtml`<td data-label="${columns[index]}">${value}</td>`,
        )}</tr>`;
    };
    return krtHtml`<section class="card card--flush"><table class="data-table data-table--stack"><caption class="visually-hidden">${routeText(
        convoy ? 'convoy.table' : 'ship.table',
    )}</caption><thead><tr><th scope="col">${routeText('ship')}</th>${columns.map(
        (name) => krtHtml`<th scope="col">${name}</th>`,
    )}</tr></thead><tbody>${ships.map((share, index) =>
        row(shipLabel(source, index), share, source.fleet?.[index]?.own ? 'route-own' : ''),
    )}${convoy ? row(routeText('convoy.total'), route, 'route-total') : ''}</tbody></table></section>`;
}

/**
 * Renders a marker for what the route guesses about its ships.
 *
 * @param {TimelineSource['job']} job its job, which names the ships
 * @returns {KrtHtml[]} one for a drive and one for a hold, each only while it holds
 */
function shipMarks(job) {
    const hold = (job.ships ?? []).some(
        ({ values, loadout }) =>
            values?.scuEstimated ||
            (loadout?.standIns ?? []).some(({ kind }) => kind !== 'QUANTUM_DRIVE'),
    );
    return [
        ...(driveEstimates(job).length > 0
            ? [label(routeText('mark.driveEstimated'), 'info')]
            : []),
        ...(hold ? [label(routeText('mark.scuEstimated'), 'info')] : []),
    ];
}

/**
 * Names the game versions the drive data of some ships is from (REQ-TRADE-016).
 *
 * @param {ApiDto<'RouteJobShip'>[]} ships the ships of the route
 * @returns {KrtHtml | null} the line, or null when nothing states a version
 */
function driveVersions(ships) {
    const versions = new Set(ships.flatMap(({ values }) => values?.drive?.gameVersion ?? []));
    return versions.size > 0
        ? krtHtml`<p class="form-hint">${routeText('driveVersion', [...versions].join(', '))}</p>`
        : null;
}

/**
 * Renders the shown route.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @param {RouteButton[]} buttons what the member can do with it, the main action first
 * @param {number | null} [tab] the position of its tab, null without tabs
 * @returns {KrtHtml} the card with figures, warnings, earnings and timeline
 */
export function routeCard(source, buttons, tab = null) {
    const { route, job, editing, mapped } = source;
    const ships = job.ships ?? [];
    const warnings = warningsOf(source);
    const deviations = job.result?.deviations;
    return krtHtml`<section class="card route-card" id="route-card" tabindex="-1"${
        tab === null
            ? krtHtml` aria-labelledby="route-card-title"`
            : krtHtml` role="tabpanel" aria-labelledby="route-tab-${tab}"`
    }>
        <div class="card-head"><div><h3 class="card-title route-card__title" id="route-card-title">${route.title}</h3><p class="text-muted">${
            ships.length > 1 ? routeText('convoy', ships.length) : shipLabel(source, 0)
        }${shipMarks(job).map((mark) => krtHtml` ${mark}`)}</p>${driveVersions(ships)}</div>
        <div class="route-actions">${buttons.map(
            ({ id, key, kind, disabled, reason }) =>
                krtHtml`<button type="button" class="btn ${kind}" data-route-action="${id}"${
                    disabled ? krtHtml` disabled` : ''
                }${reason ? krtHtml` title="${reason}"` : ''}>${routeText(key)}</button>`,
        )}</div></div>
        ${editing?.bar}
        ${job.result ? refusalBox(job.result) : ''}
        ${deviations ? comparedFigures(deviations) : ''}
        ${deviations ? deviationBox(source) : ''}
        ${deviations ? '' : changeBlock(source)}
        ${keyFigures(source)}
        ${mapped ? mapsPlace() : ''}
        ${
            warnings.length > 0
                ? krtHtml`<ul class="route-warnings" aria-label="${routeText('warnings')}">${warnings.map(
                      ({ kind, text }) => krtHtml`<li data-warning="${kind}">${text}</li>`,
                  )}</ul>`
                : ''
        }
        ${earningsTable(source)}
        <h3 class="section-title">${routeText('timeline')}</h3>
        ${rangeNote(route.stops ?? [])}
        ${editing?.pins}
        ${timeline(source)}
    </section>`;
}
