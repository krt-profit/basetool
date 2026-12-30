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

/** What an edit step did to the plan before it (REQ-TRADE-051, REQ-TRADE-057). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { flightOf } from '/js/traderoute/mission-plan.js';
import { besideExpected, isCautious } from '/js/traderoute/route-cautious.js';
import { comparedFigures } from '/js/traderoute/route-deviations.js';
import { decimal, money, signed } from '/js/traderoute/route-format.js';
import { shipLabel } from '/js/traderoute/route-timeline.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { TimelineSource } from '/js/traderoute/route-timeline.js' */

/** @typedef {ApiDto<'TradeRouteChangeLine'>} ChangeLine */
/** @typedef {ApiDto<'TradeRouteDifference'>} Difference */

/** The groups of the change list in their order, with the statuses each one holds. */
const CHANGE_GROUPS = /** @type {const} */ ([
    ['unsellable', ['NOT_SELLABLE_AS_PLANNED']],
    ['dropped', ['DROPPED']],
    ['changed', ['CHANGED', 'REDUCED']],
    ['new', ['NEW']],
]);

/** The statuses of a line that stayed as it was. */
const SAME = ['UNCHANGED', 'KEPT'];

/**
 * Whether an edit left a purchase and its sale as they were.
 *
 * @param {ChangeLine} line the line of the change
 * @returns {boolean} true when nothing changed
 */
export function isUnchanged({ status }) {
    return SAME.includes(status ?? '');
}

/**
 * Compares two values.
 *
 * @param {number | null | undefined} before the old value
 * @param {number | null | undefined} now the new value
 * @returns {Difference} both with their difference, which an unknown value has none of
 */
export function compared(before, now) {
    if (typeof before !== 'number' || typeof now !== 'number') {
        return { before: before ?? undefined, now: now ?? undefined };
    }
    const difference = now - before;
    return {
        before,
        now,
        difference,
        percent: before === 0 ? undefined : (difference / Math.abs(before)) * 100,
    };
}

/**
 * Sorts the changed lines into the groups of the list.
 *
 * @param {ChangeLine[]} lines the lines of the change
 * @returns {{ groups: [string, ChangeLine[]][], same: number }} the groups that hold a line, and how
 *     many lines stayed as they were
 */
export function changeGroups(lines) {
    /** @type {[string, ChangeLine[]][]} */
    const groups = CHANGE_GROUPS.map(([name, statuses]) => [
        name,
        lines.filter(({ status }) => statuses.some((one) => one === status)),
    ]);
    return {
        groups: groups.filter(([, held]) => held.length > 0),
        same: lines.filter(isUnchanged).length,
    };
}

/**
 * Writes the amount of a changed line.
 *
 * @param {ChangeLine} line the line
 * @returns {string} the old and the new amount, one of them where there is no other
 */
function amount({ status, scuBefore = 0, scuAfter = 0 }) {
    if (status === 'NEW') return `${decimal(scuAfter)} SCU`;
    if (scuAfter === 0) return `${decimal(scuBefore)} SCU`;
    return `${decimal(scuBefore)} → ${decimal(scuAfter)} SCU`;
}

/**
 * Formats the change in profit on one ship.
 *
 * @param {number} old the earlier profit
 * @param {number} now the new profit
 * @returns {string} both profits and the absolute difference
 */
function profitChange(old, now) {
    return `${money(old)} → ${money(now)} (${signed(now - old, money)})`;
}

/**
 * Compares a ship's expected profit and the profit at the cautious prices.
 *
 * @param {ApiDto<'TradeRouteFigures'>} before the plan before the edit
 * @param {ApiDto<'TradeRouteShare'>} ship the new plan for the ship
 * @param {number} index the ship's place in the convoy
 * @returns {KrtHtml} the expected comparison and any different cautious one
 */
function shipProfits(before, ship, index) {
    const old = before.profitPerShip?.[index] ?? 0;
    const now = ship.profit ?? 0;
    const earlier = before.cautiousProfitPerShip?.[index] ?? old;
    const current = ship.cautious?.profit ?? now;
    const expected = profitChange(old, now);
    if (earlier === old && current === now) return krtHtml`${expected}`;
    return krtHtml`${expected} <span${current < 0 ? krtHtml` class="text-warning"` : ''}>${routeText(
        'cautious',
        profitChange(earlier, current),
    )}</span>`;
}

/**
 * Compares the effective hold, box sizes and drive performance of two catalogue ships.
 *
 * @param {ApiDto<'RouteJobShip'>} one a ship of the earlier plan
 * @param {ApiDto<'RouteJobShip'>} other the ship at its position
 * @returns {boolean} whether they carry and fly the same
 */
function sameCapabilities(one, other) {
    const sizes = one.values?.containerSizes ?? [];
    const boxes = other.values?.containerSizes ?? [];
    const first = one.values?.drive?.values;
    const second = other.values?.drive?.values;
    return (
        one.plannedScu === other.plannedScu &&
        sizes.length === boxes.length &&
        sizes.every((size, index) => size === boxes[index]) &&
        first?.driveSpeed === second?.driveSpeed &&
        first?.engageSpeed === second?.engageSpeed &&
        first?.stageOneAcceleration === second?.stageOneAcceleration &&
        first?.stageTwoAcceleration === second?.stageTwoAcceleration &&
        first?.spoolUpSeconds === second?.spoolUpSeconds &&
        first?.cooldownSeconds === second?.cooldownSeconds
    );
}

/**
 * Whether the same ships fly in the same order.
 *
 * @param {TimelineSource} source the shown plan with its edit step
 * @returns {boolean} whether the profits can be compared by position
 */
function sameFleet({ editing, job }) {
    const previous = editing?.previousJob;
    if (previous === undefined) return true;
    const ships = job.ships ?? [];
    if (previous?.ships?.length !== ships.length) return false;
    const earlier = previous.ships;
    /** @type {number[]} */
    const repeated = [];
    for (const [index, ship] of ships.entries()) {
        const old = earlier[index];
        if (
            old.shipTypeId !== ship.shipTypeId ||
            (old.hangarShipId ?? null) !== (ship.hangarShipId ?? null)
        )
            return false;
        if (ship.hangarShipId) continue;
        if (
            ships.some(
                (other, at) =>
                    at !== index && !other.hangarShipId && other.shipTypeId === ship.shipTypeId,
            )
        ) {
            repeated.push(index);
        }
    }
    if (repeated.length === 0) return true;
    const before = flightOf(previous).ships;
    const now = flightOf(job).ships;
    return repeated.every(
        (index) =>
            before[index].startingCapital === now[index].startingCapital &&
            before[index].reservedScu === now[index].reservedScu &&
            before[index].chosenDriveId === now[index].chosenDriveId &&
            before[index].driveId === now[index].driveId &&
            sameCapabilities(earlier[index], ships[index]),
    );
}

/**
 * Renders one line of shares in convoy order.
 *
 * @param {string} title the plan the shares belong to
 * @param {KrtHtml[]} shares each ship's name and profit
 * @returns {KrtHtml} the labelled shares
 */
function convoyLine(title, shares) {
    return krtHtml`<p class="form-hint"><strong>${title}:</strong> ${krtHtml.join(shares, ' · ')}</p>`;
}

/**
 * Shows each ship's profits on its own plan when the fleet changes.
 *
 * @param {TimelineSource} source the shown plan
 * @param {ApiDto<'TradeRouteFigures'>} before the plan before the edit
 * @returns {KrtHtml | null} the comparison where either plan is a convoy
 */
function convoyProfits(source, before) {
    const ships = source.route.ships ?? [];
    const profits = before.profitPerShip ?? [];
    if (ships.length <= 1 && profits.length <= 1) return null;
    const compare = profits.length === ships.length && sameFleet(source);
    const title = routeText('convoy.table');
    const current = ships.map((ship, index) => {
        const value = compare
            ? shipProfits(before, ship, index)
            : krtHtml`${money(ship.profit)} ${besideExpected(ship.profit, ship.cautious?.profit)}`;
        return krtHtml`${shipLabel(source, index)} ${value}`;
    });
    if (compare || profits.length === 0) return convoyLine(title, current);
    const previous = source.editing?.previousJob;
    const earlier = previous ? { ...source, job: previous, fleet: undefined } : null;
    const old = profits.map((profit, index) => {
        const name = earlier ? shipLabel(earlier, index) : `${routeText('ship')} ${index + 1}`;
        return krtHtml`${name} ${money(profit)} ${besideExpected(profit, before.cautiousProfitPerShip?.[index])}`;
    });
    return krtHtml`${convoyLine(routeText('before', title), old)}${convoyLine(title, current)}`;
}

/**
 * Renders the figures, the change list and what each ship of a convoy earns beside the plan before.
 *
 * @param {TimelineSource} source what the route is drawn from
 * @returns {KrtHtml | null} the block, or null for a route without a plan before it
 */
export function changeBlock(source) {
    const { route } = source;
    const { change } = route;
    if (!change) return null;
    const { before = {}, lines = [], keptPlan } = change;
    const { groups, same } = changeGroups(lines);
    const unsellable = lines.filter(({ status }) => status === 'NOT_SELLABLE_AS_PLANNED').length;
    const reduced = lines.filter(({ status }) => status === 'REDUCED').length;
    const careful =
        isCautious(before.profit, before.cautious?.profit) ||
        isCautious(route.profit, route.cautious?.profit);
    return krtHtml`<section class="route-changes" aria-label="${routeText('changes')}">
        ${source.editing?.step ? krtHtml`<p class="text-muted">${source.editing.step}</p>` : ''}
        ${
            keptPlan
                ? krtHtml`<div class="route-kept"><p><strong>${routeText('kept.title')}</strong> ${routeText(
                      'kept.text',
                      unsellable,
                      reduced,
                  )}</p><button type="button" class="btn btn-outline" data-route-edit="replan">${routeText(
                      'kept.replan',
                  )}</button></div>`
                : ''
        }
        ${comparedFigures(
            {
                profit: compared(before.profit, route.profit),
                seconds: compared(before.seconds, route.seconds),
                profitPerHour: compared(before.profitPerHour, route.profitPerHour),
            },
            careful
                ? compared(
                      before.cautious?.profit ?? before.profit,
                      route.cautious?.profit ?? route.profit,
                  )
                : undefined,
        )}
        ${groups.map(
            ([name, held]) =>
                krtHtml`<div data-change="${name}"><h4>${routeText(`change.${name}`)}</h4><ul>${held.map(
                    (line) =>
                        krtHtml`<li>${line.commodityName} · ${line.buyTerminalName} → ${line.sellTerminalName}: ${amount(line)}</li>`,
                )}</ul></div>`,
        )}
        <p class="form-hint">${
            groups.length === 0 ? routeText('change.none') : countText('change.same', same)
        }</p>
        ${convoyProfits(source, before)}
    </section>`;
}
