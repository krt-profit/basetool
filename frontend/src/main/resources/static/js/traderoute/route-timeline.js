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

/** The timeline of a route: its stops, their cargo and the ways between them (REQ-TRADE-076). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { age, decimal, distance, duration, money, signed } from '/js/traderoute/route-format.js';
import { commodityMarkers, label, marker } from '/js/traderoute/route-markers.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteRatings } from '/js/traderoute/route-ratings.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */
/** @typedef {ApiDto<'TradeRouteStop'>} Stop */
/** @typedef {ApiDto<'TradeRouteTrade'>} Trade */
/** @typedef {NonNullable<Trade['side']>} TradeSide */
/** @typedef {ApiDto<'TradeRouteLeg'>} Leg */
/** @typedef {ApiDto<'RouteJob'>} RouteJob */
/** @typedef {ApiDto<'TradeRouteTradeDeviation'>} TradeDeviation */

/**
 * What the timeline is drawn from.
 *
 * @typedef {object} TimelineSource
 * @property {Route} route the route
 * @property {RouteJob} job its job, with the request and the ships
 * @property {RouteChoices} choices the choices, which know the terminals and commodities
 * @property {Pick<RouteRatings, 'at'>} ratings the ratings of its stops
 * @property {EditMarkup} [editing] the controls that change the route, left out where nobody edits it
 * @property {PlannedShip[]} [fleet] the names of its ships, left out where the choices name them
 */

/**
 * A ship of a route that a mission unit flies.
 *
 * @typedef {{ name: string, own: boolean }} PlannedShip its name and whether the member flies along
 */

/**
 * The controls of an edited route.
 *
 * @typedef {object} EditMarkup
 * @property {string} step what the last step did
 * @property {KrtHtml} bar undo, redo and what works on the whole route
 * @property {KrtHtml} pins how many stops are fixed and the search for the others
 * @property {(index: number) => KrtHtml | null} stop the controls of a stop, null for a round trip's
 *     return
 * @property {(position: number) => KrtHtml | null} gap the button that adds a stop at a position,
 *     null where none can go
 * @property {(trade: TradeAtStop) => KrtHtml} trade the button that marks a trade
 * @property {(index: number, sides: string[]) => KrtHtml[]} marks a row per mark of a stop
 * @property {(index: number) => 'start' | 'end' | 'appended' | null} role what a stop is to a route
 *     that is built stop by stop, null for every other route
 * @property {string} full why no further stop fits, empty while one does
 */

/**
 * Names a ship of a route.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @param {number} index its position among the ships of the route
 * @returns {string} its name, numbered in a convoy
 */
export function shipLabel({ job, choices, fleet }, index) {
    const ships = job.ships ?? [];
    const name =
        fleet?.[index]?.name ?? choices.shipName(ships[index] ?? {}) ?? routeText('ship.unknown');
    return ships.length > 1 ? `${index + 1} · ${name}` : name;
}

/**
 * Lists why the drives of a route are estimates.
 *
 * @param {RouteJob} job its job, which names the ships
 * @returns {string[]} the reasons, each once
 */
export function driveEstimates({ ships = [] }) {
    return [...new Set(ships.flatMap(({ values }) => values?.drive?.estimates ?? []))];
}

/**
 * Marks a duration, or a figure that follows from it, as an estimate.
 *
 * @param {Route} route the route it belongs to
 * @param {RouteJob} job its job, which names the ships
 * @returns {string} what stands before the figure, empty for a known or an unknown duration
 */
export function guessMark({ estimated, seconds }, job) {
    const guessed = estimated || driveEstimates(job).length > 0;
    return guessed && typeof seconds === 'number' ? '≈ ' : '';
}

/**
 * Says what counts for a ship whose chosen loadout is gone.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @param {number} index the position of the ship
 * @returns {string} that the active or the factory loadout counts
 */
export function goneLoadoutText(source, index) {
    const counts = source.job.ships?.[index]?.loadout?.loadoutId ? 'ACTIVE' : 'DEFAULT';
    return routeText(`warn.loadoutGone.${counts}`, shipLabel(source, index));
}

/**
 * Renders a symbol of a stop, struck through where the place lacks what it stands for and named
 * unknown where nobody knows.
 *
 * @param {string} key the text of what it stands for
 * @param {boolean | null | undefined} present whether the place has it, or nothing when unknown
 * @returns {KrtHtml} the symbol
 */
function symbol(key, present) {
    if (present === null || present === undefined) {
        return krtHtml`<span class="route-symbol text-muted">${routeText('symbol.unknown', routeText(key))}</span>`;
    }
    return present
        ? krtHtml`<span class="route-symbol">${routeText(key)}</span>`
        : krtHtml`<s class="route-symbol"><span class="visually-hidden">${routeText(
              'symbol.without',
          )} </span>${routeText(key)}</s>`;
}

/**
 * Renders the price a cargo line had when the route was stored.
 *
 * @param {TradeDeviation} deviation what became of the trade
 * @returns {KrtHtml} the old price with its change, highlighted when it changed much
 */
function oldPrice({ price = {}, priceHighlighted }) {
    const percent =
        typeof price.percent === 'number'
            ? ` · ${signed(price.percent, (value) => decimal(value, 1))} %`
            : '';
    const text = routeText('before', decimal(price.before ?? 0, 2)) + percent;
    return priceHighlighted
        ? krtHtml`<strong class="text-warning">${text}</strong>`
        : krtHtml`<span class="text-muted">${text}</span>`;
}

/**
 * Renders a planned trade the shown plan does not hold any more.
 *
 * @param {TradeDeviation} deviation the trade
 * @returns {KrtHtml} the struck row with its reasons
 */
function dropped({ side, commodityName, plannedScu = 0, remainingScu, kinds = [] }) {
    const reasons = kinds.map((kind) =>
        routeText(`deviation.${kind}`, decimal(remainingScu ?? 0), decimal(plannedScu)),
    );
    return krtHtml`<li class="route-cargo route-cargo--dropped" data-side="${side}"><s>${routeText(
        `side.${side}`,
    )} ${commodityName} · ${decimal(plannedScu)} SCU</s> <span class="text-muted">${
        reasons.join(', ') || routeText('deviation.unplanned')
    }</span></li>`;
}

/**
 * Adds up what the plan before and the shown one trade of a commodity at a terminal.
 *
 * @param {Pick<Trade, 'side' | 'commodityId'>} trade the commodity and what the route does with it
 * @param {string | undefined} terminalId the terminal
 * @param {Route} route the route
 * @returns {{ before: number, after: number } | null} both amounts, or null without a plan before
 */
export function amountsOf({ side, commodityId }, terminalId, { change }) {
    if (!change) return null;
    const lines = (change.lines ?? []).filter(
        (line) =>
            line.commodityId === commodityId &&
            (side === 'SALE' ? line.sellTerminalId : line.buyTerminalId) === terminalId,
    );
    return {
        before: lines.reduce((sum, { scuBefore = 0 }) => sum + scuBefore, 0),
        after: lines.reduce((sum, { scuAfter = 0 }) => sum + scuAfter, 0),
    };
}

/**
 * Renders what an edit did to a line of cargo.
 *
 * @param {Trade} trade the trade
 * @param {string | undefined} terminalId its terminal
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml | null} the mark, or null for a line that stayed
 */
function changeMark(trade, terminalId, { route, job }) {
    const amounts = amountsOf(trade, terminalId, route);
    if (!amounts || amounts.before === amounts.after) return null;
    if (amounts.before === 0) return marker('new');
    if (job.result?.deviations) return null;
    const before = routeText('before', `${decimal(amounts.before)} SCU`);
    return krtHtml`${marker(route.change?.keptPlan ? 'reduced' : 'changed')}<span class="text-muted">${before}</span>`;
}

/**
 * Renders the cargo the plan before had at a stop and the shown one has not.
 *
 * @param {Stop} stop the stop
 * @param {TradeSide[]} sides what the route can do there
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml[]} the struck rows with their reasons
 */
function lost({ terminalId, trades = [] }, sides, { route, job }) {
    if (job.result?.deviations) return [];
    return sides.flatMap((side) =>
        (route.change?.lines ?? [])
            .filter(
                (line) =>
                    (line.scuAfter ?? 0) === 0 &&
                    (side === 'SALE' ? line.sellTerminalId : line.buyTerminalId) === terminalId &&
                    !trades.some(
                        (trade) => trade.side === side && trade.commodityId === line.commodityId,
                    ),
            )
            .map(
                ({ status, commodityName, scuBefore = 0 }) =>
                    krtHtml`<li class="route-cargo route-cargo--dropped" data-side="${side}"><s>${routeText(
                        `side.${side}`,
                    )} ${commodityName} · ${decimal(scuBefore)} SCU</s> <span class="text-muted">${routeText(
                        status === 'NOT_SELLABLE_AS_PLANNED'
                            ? 'change.unsellable'
                            : 'change.dropped',
                    )}</span></li>`,
            ),
    );
}

/**
 * Renders a line of cargo.
 *
 * @param {Trade} trade the trade
 * @param {{ index: number, terminalId: string | undefined }} at the position of its stop and its terminal
 * @param {TradeDeviation | undefined} deviation what became of it since the route was stored
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml} the row
 */
function cargo(trade, { index, terminalId }, deviation, source) {
    const { side, commodityId, commodityName, scu = 0, price = 0, offeredScu } = trade;
    const { availability, reportedAt, scuPerShip = [] } = trade;
    const open = offeredScu === null || offeredScu === undefined;
    const planned = deviation?.plannedScu ?? scu;
    const split = scuPerShip
        .map((part, index) => (part > 0 ? `${shipLabel(source, index)}: ${decimal(part)} SCU` : ''))
        .filter(Boolean)
        .join(' · ');
    return krtHtml`<li class="route-cargo" data-side="${side}">
        <span class="route-cargo__what"><span class="route-cargo__side">${routeText(
            `side.${side}`,
        )}</span> <strong>${commodityName}</strong> ${commodityMarkers(
            source.choices.commodity(commodityId),
        )}${trade.age === 'STALE' ? marker('stale') : ''}${
            side === 'SALE' && open ? marker('demandUnknown') : ''
        }${changeMark(trade, terminalId, source)}</span>
        <span class="route-cargo__sum"><span>${`${decimal(scu)} SCU`}</span><span>${`${decimal(
            price,
            2,
        )} aUEC/SCU`}</span><strong>${money(scu * price)}</strong>${
            deviation?.price ? oldPrice(deviation) : ''
        }${
            planned !== scu
                ? krtHtml`<span class="text-muted">${routeText('before', `${decimal(planned)} SCU`)}</span>`
                : ''
        }</span>
        <span class="route-cargo__trust text-muted"><span>${routeText('price.age', age(reportedAt))}</span><span>${
            open ? '' : routeText(`offered.${side}`, decimal(offeredScu))
        }</span>${
            availability
                ? krtHtml`<span>${routeText(
                      'rating.availability',
                      decimal(availability.value ?? 0),
                  )} (${countText('rating.members', availability.members ?? 0)})</span>${
                      availability.conclusive ? '' : marker('fewReports')
                  }`
                : ''
        }</span>
        ${scuPerShip.length > 1 ? krtHtml`<span class="route-cargo__split text-muted">${split}</span>` : ''}
        ${source.editing && side && commodityId ? source.editing.trade({ stop: index, commodityId, side }) : ''}
    </li>`;
}

/**
 * Renders what each ship of a convoy trades at a stop.
 *
 * @param {Stop} stop the stop
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml | null} the list per ship, or null for a single ship
 */
function perShip({ trades = [] }, source) {
    const ships = source.job.ships ?? [];
    if (ships.length < 2) return null;
    return krtHtml`<details class="route-group route-per-ship"><summary><span class="route-group__name">${routeText('perShip')}</span></summary><ul>${ships.map(
        (_ship, index) => {
            const own = trades.filter(({ scuPerShip = [] }) => (scuPerShip[index] ?? 0) > 0);
            const jobs = own
                .map(
                    ({ side, commodityName, scuPerShip = [] }) =>
                        `${routeText(`side.${side}`)} ${commodityName} ${decimal(scuPerShip[index])} SCU`,
                )
                .join(', ');
            return krtHtml`<li${source.fleet?.[index]?.own ? krtHtml` class="route-own"` : ''}><strong>${shipLabel(source, index)}</strong> ${
                jobs || routeText('perShip.idle')
            }</li>`;
        },
    )}</ul></details>`;
}

/**
 * Renders how long a stop takes and what that consists of.
 *
 * @param {Stop} stop the stop
 * @returns {KrtHtml} the line
 */
function stopTime({
    overheadSeconds = 0,
    surchargeSeconds = 0,
    loadingSeconds = 0,
    loadingModes = [],
    estimates = [],
    autoLoadFee,
}) {
    const modes = loadingModes.map((mode) => routeText(`mode.${mode}`)).join(' + ');
    const parts = [
        overheadSeconds > 0 && routeText('time.overhead', duration(overheadSeconds)),
        loadingSeconds > 0 && routeText('time.loading', duration(loadingSeconds), modes),
        surchargeSeconds > 0 && routeText('time.surcharge', duration(surchargeSeconds)),
    ].filter(Boolean);
    const reasons = estimates.map((reason) => routeText(`estimate.${reason}`)).join(', ');
    return krtHtml`<p class="trade-stop__time">${routeText(
        'time.stop',
        duration(overheadSeconds + surchargeSeconds + loadingSeconds),
    )}${parts.length > 0 ? krtHtml` <span class="text-muted">(${parts.join(' + ')})</span>` : ''} ${
        reasons ? marker('estimated', reasons) : ''
    }${
        typeof autoLoadFee === 'number'
            ? krtHtml`<br><span class="text-muted">${routeText('time.fee', money(autoLoadFee))}</span>`
            : ''
    }</p>`;
}

/**
 * Renders a stop.
 *
 * @param {Stop} stop the stop
 * @param {number} index its position in the route
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml} its tile
 */
function stopTile(stop, index, source) {
    const { route, job, choices } = source;
    const last = index === (route.stops ?? []).length - 1;
    const back = last && route.roundTrip === true;
    const { terminalId, terminalName, locationKind, bodyName, starSystemName } = stop;
    const { violations = [], trades = [] } = stop;
    const terminal = choices.terminal(terminalId);
    /** @type {Partial<ApiDto<'RouteRequest'>>} */
    const request = job.request ?? {};
    const deviation = (job.result?.deviations?.stops ?? []).find((entry) => entry.stop === index);
    const changed = deviation?.trades ?? [];
    const became = (/** @type {{ side?: string, commodityId?: string }} */ trade) =>
        changed.find(
            ({ side, commodityId }) => side === trade.side && commodityId === trade.commodityId,
        );
    const gone = changed.filter(
        ({ side, commodityId }) =>
            !trades.some((trade) => trade.side === side && trade.commodityId === commodityId),
    );
    const broken = deviation?.obstacle || changed.some(({ kinds = [] }) => kinds.length > 0);
    /** @type {TradeSide[]} */
    const sides = back
        ? ['SALE']
        : route.roundTrip && index === 0
          ? ['PURCHASE']
          : ['SALE', 'PURCHASE'];
    const vanished = [...gone.map(dropped), ...lost(stop, sides, source)];
    const marked = source.editing?.marks(index, sides) ?? [];
    const pinned = source.editing && stop.pinned && !back;
    const forced = (request.forcedTerminalIds ?? []).includes(terminalId ?? '');
    const role = back ? null : source.editing?.role(index);
    const isStart = terminalId === request.startTerminalId && index === 0;
    const isEnd = terminalId === request.endTerminalId && last;
    const place = [routeText(`kind.${locationKind}`), bodyName, starSystemName]
        .filter(Boolean)
        .join(' · ');
    return krtHtml`<li class="card card--inset trade-stop${broken ? ' trade-stop--broken' : ''}${pinned ? ' trade-stop--pinned' : ''}" id="route-stop-${index}" data-route-stop-tile="${index}" tabindex="-1">
        <div class="trade-stop__head"><span class="trade-stop__number" aria-hidden="true">${index + 1}</span>
        <div><h4 class="trade-stop__name"><span class="visually-hidden">${routeText(
            'stop.number',
            index + 1,
        )} </span>${terminalName}</h4><p class="text-muted">${place}${
            back ? ` · ${routeText('stop.back')}` : ''
        }</p></div></div>
        <div class="route-marks">${forced ? marker('forced') : ''}${
            isStart || role === 'start' ? marker('start') : ''
        }${isEnd || role === 'end' ? marker('end') : ''}${
            role === 'appended' ? marker('appended') : stop.inserted ? marker('inserted') : ''
        }${violations.map((violation) =>
            label(routeText('marker.violates', routeText(`violation.${violation}`)), 'warning'),
        )}</div>
        ${
            terminal
                ? krtHtml`<p class="route-symbols">${symbol('refuelling', terminal.refuelling)}${symbol(
                      'armistice',
                      terminal.armistice,
                  )}${symbol('monitored', terminal.monitored)}${(terminal.loadingModes ?? []).map(
                      (mode) => symbol(`mode.${mode}`, true),
                  )}</p>`
                : ''
        }
        ${deviation?.obstacle ? krtHtml`<p class="text-danger">${routeText(`obstacle.${deviation.obstacle}`)}</p>` : ''}
        ${source.ratings.at(stop, index)}
        ${
            trades.length + vanished.length + marked.length > 0
                ? krtHtml`<ul class="route-cargos">${trades.map((trade) => cargo(trade, { index, terminalId }, became(trade), source))}${vanished}${marked}</ul>`
                : krtHtml`<p class="text-muted">${routeText('stop.empty')}</p>`
        }
        ${perShip(stop, source)}${stopTime(stop)}
        ${back ? '' : (source.editing?.stop(index) ?? '')}
    </li>`;
}

/**
 * Adds up the cargo aboard on each leg.
 *
 * @param {Route} route the route
 * @returns {number[]} the SCU aboard all ships after each stop but the last
 */
export function aboard({ stops = [] }) {
    let scu = 0;
    return stops.slice(0, -1).map(({ trades = [] }) => {
        for (const trade of trades) scu += (trade.side === 'SALE' ? -1 : 1) * (trade.scu ?? 0);
        return scu;
    });
}

/**
 * Lists the systems a leg crosses.
 *
 * @param {Leg} leg the leg
 * @returns {{ from: string, to: string }[]} the crossed jump connections in their order
 */
function crossings({ sections = [] }) {
    return sections.flatMap(({ tunnel }) =>
        tunnel ? [{ from: tunnel.fromSystemName ?? '?', to: tunnel.toSystemName ?? '?' }] : [],
    );
}

/**
 * Renders the box that tells which way not to fly (REQ-TRADE-030).
 *
 * @param {Leg} leg the leg
 * @returns {KrtHtml | null} the box, or null without a detour
 */
function detourBox(leg) {
    const { detour } = leg;
    if (!detour) return null;
    const closed = (detour.closed ?? [])
        .map(
            ({ tunnel, reason }) =>
                `${tunnel?.fromSystemName} – ${tunnel?.toSystemName} (${routeText(`closed.${reason}`)})`,
        )
        .join(', ');
    const systems = crossings(leg);
    const by = systems.slice(0, -1).map(({ to }) => to);
    const extra =
        typeof detour.extraSeconds === 'number'
            ? duration(detour.extraSeconds)
            : distance(detour.extraMetres);
    return krtHtml`<p class="alert alert-warning route-detour">${routeText('detour.not', closed)}${
        by.length > 0 ? ` ${routeText('detour.via', by.join(', '))}` : ''
    } ${routeText('detour.extra', extra)}</p>`;
}

/**
 * Renders the way between two stops.
 *
 * @param {Leg} leg the leg
 * @param {number} loaded the SCU aboard
 * @param {number} hold the SCU all ships plan with
 * @param {string[]} drives why the drives behind its time are estimates
 * @returns {KrtHtml} the leg
 */
function legLine(leg, loaded, hold, drives) {
    const { seconds, metres, gap, estimates = [], points = [] } = leg;
    const reasons = [...estimates, ...(gap ? [] : drives)]
        .map((reason) => routeText(`estimate.${reason}`))
        .join(', ');
    const jumps = crossings(leg);
    const crossing = (leg.sections ?? []).some(({ kind }) => kind === 'CROSSING');
    const gateways = [jumps[0]?.from, ...jumps.map(({ to }) => to)].filter(Boolean).join(' → ');
    const way = points.map(({ name, nameDe }) => localisedName(name, nameDe)).join(' → ');
    return krtHtml`<li class="trade-leg"${way ? krtHtml` title="${way}"` : ''}><span class="trade-leg__figures"><strong>${
        reasons ? '≈ ' : ''
    }${gap ? routeText(`gap.${gap}`) : duration(seconds)}</strong><span>${distance(metres)}</span>${
        jumps.length > 0
            ? krtHtml`<span>${countText('leg.jumps', jumps.length)}${
                  crossing ? ` (${routeText('leg.crossing')})` : ''
              }</span>`
            : ''
    }<span>${routeText('leg.aboard', decimal(loaded), decimal(hold))}</span>${
        reasons ? marker('estimated', reasons) : ''
    }</span>${gateways ? krtHtml`<span class="text-muted">${gateways}</span>` : ''}${detourBox(leg)}</li>`;
}

/**
 * Renders the timeline.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml} the stops with the legs between them
 */
export function timeline(source) {
    const { route, editing } = source;
    const { stops = [], legs = [] } = route;
    const gap = (/** @type {number} */ position) => {
        const button = editing?.gap(position);
        return button ? krtHtml`<li class="trade-leg">${button}</li>` : null;
    };
    const loaded = aboard(source.route);
    const hold = (source.job.ships ?? []).reduce((sum, { plannedScu = 0 }) => sum + plannedScu, 0);
    const drives = driveEstimates(source.job);
    return krtHtml`<ol class="route-timeline">${stops.map(
        (stop, index) =>
            krtHtml`${index > 0 && legs[index - 1] ? legLine(legs[index - 1], loaded[index - 1], hold, drives) : ''}${gap(index)}${stopTile(
                stop,
                index,
                source,
            )}`,
    )}${gap(stops.length)}</ol>${editing?.full ? krtHtml`<p class="form-hint">${editing.full}</p>` : ''}`;
}
