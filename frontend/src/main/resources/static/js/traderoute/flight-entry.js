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

/** The ended flights of a member: their detail and their end (REQ-TRADE-150, REQ-TRADE-163). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { askLast, ReadFailure } from '/js/kernel/last-wish.js';
import { openOwnDialog } from '/js/kernel/own-dialog.js';
import { showKrtConfirm } from '/js/kernel/toast.js';
import { answerWithin } from '/js/traderoute/answer-time.js';
import { timers } from '/js/traderoute/browser-flight.js';
import { amounts } from '/js/traderoute/flight-amounts.js';
import { isTicked } from '/js/traderoute/flight-state.js';
import { lossOf } from '/js/traderoute/lost-answer.js';
import { addressPart } from '/js/traderoute/route-address.js';
import { money } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @typedef {ApiDto<'FlightHistoryDetail'>} EndedFlight */

/** The address of the ended flights. */
const ENTRIES = '/api/proxy/trade-routes/flight-history';

/** The dialog that shows an ended flight. */
const DIALOG = 'flight-entry-modal';

/**
 * Renders what was traded at each stop.
 *
 * @param {EndedFlight} entry the ended flight
 * @returns {KrtHtml} the stops in flying order, each with its loading jobs
 */
export function entryStops({ route, ships = [], trades = [] }) {
    return krtHtml`<ol class="flight-entry">${(route?.stops ?? []).map((stop, index) => {
        const here = trades.filter((trade) => trade.stop === index);
        return krtHtml`<li class="card card--inset"><h3 class="trade-stop__name">${stop.terminalName}</h3>${
            here.length > 0
                ? krtHtml`<ul class="flight-jobs">${here.map(
                      (trade) =>
                          krtHtml`<li class="flight-entry__trade" data-side="${trade.side}"><span><span class="route-cargo__side">${routeText(
                              `side.${trade.side}`,
                          )}</span> <strong>${trade.commodityName ?? routeText('chip.gone')}</strong>${
                              ships.length > 1
                                  ? krtHtml` <span class="text-muted">${routeText('entry.ship', (trade.ship ?? 0) + 1)}</span>`
                                  : ''
                          }</span><span>${amounts(trade)}${
                              isTicked(trade) ? '' : ` · ${routeText('entry.open')}`
                          }</span></li>`,
                  )}</ul>`
                : krtHtml`<p class="text-muted">${routeText('entry.nothing')}</p>`
        }</li>`;
    })}</ol>`;
}

/**
 * Names the page that plans the stops of an ended flight anew (REQ-TRADE-151).
 *
 * @param {string} id the entry
 * @returns {string} the address
 */
export function flownAgain(id) {
    return `/trade-routes?flown=${addressPart(id)}`;
}

/**
 * Finds the entry of a flight whose end was not answered. A member flies one flight after the other, so it is
 * the first one that ended after the flight was last seen, and so do the crews of a mission route.
 *
 * @param {ApiDto<'MemberFlight'>} flight the flight as it was last seen
 * @param {string} [url] where the ended flights are read, the member's own ones when left out
 * @returns {Promise<string | null>} the entry, or null when none can be read
 */
export async function entryOf({ lastWriteAt = '' }, url = ENTRIES) {
    const since = Date.parse(lastWriteAt);
    try {
        /** @type {ApiDto<'FlightHistoryLine'>[]} */
        const entries = await krtFetch.getJson(url);
        return entries.filter(({ endedAt = '' }) => Date.parse(endedAt) > since).at(-1)?.id ?? null;
    } catch (_ignored) {
        return null;
    }
}

/**
 * Names the address of an own ended flight.
 *
 * @param {string} id the entry
 * @returns {string} the address
 */
export function ownEntryUrl(id) {
    return `${ENTRIES}/${addressPart(id)}`;
}

/**
 * Reads an ended flight.
 *
 * @param {string} url the address of the entry
 * @returns {Promise<EndedFlight | null>} the flight, or null when it cannot be read in time
 */
export async function readEntry(url) {
    try {
        return await answerWithin(krtFetch.getJson(url), null, timers);
    } catch (_ignored) {
        return null;
    }
}

/**
 * Opens the detail of an ended flight.
 *
 * @param {string} url the address of the entry
 * @param {{ again: string, save: (title: string) => void } | null} own the page that plans an own flight
 *     anew and what saves its route, null for the flight of a mission
 */
export async function openEntry(url, own) {
    const entry = await askLast({ what: url }, async () => {
        const found = await readEntry(url);
        if (!found) throw new ReadFailure(routeText('entry.lost'));
        return found;
    });
    if (!entry) return;
    const { title = '', outcome, stopReached = 0, earned, planned } = entry.line ?? {};
    const part = (/** @type {string} */ name) =>
        /** @type {HTMLElement} */ (document.getElementById(`flight-entry-${name}`));
    part('route').textContent = title;
    part('outcome').textContent = routeText(`entry.outcome.${outcome}`, stopReached);
    part('outcome').classList.toggle('chip--success', outcome === 'FINISHED');
    part('money').textContent = routeText('entry.money', money(earned), money(planned));
    krtHtml.set(part('stops'), entryStops(entry));
    part('acts').hidden = own === null;
    if (own) {
        /** @type {HTMLAnchorElement} */ (part('again')).href = own.again;
        part('save').onclick = () => {
            krtModal.close(DIALOG);
            own.save(title);
        };
    }
    openOwnDialog(DIALOG);
}

/**
 * Reads whether an ended flight is gone.
 *
 * @param {string} id the entry
 * @returns {Promise<{} | null>} an empty answer once it is gone
 */
async function goneEntry(id) {
    /** @type {ApiDto<'FlightHistoryLine'>[]} */
    const entries = await krtFetch.getJson(ENTRIES);
    return entries.some((entry) => entry.id === id) ? null : {};
}

/**
 * Asks whether to delete an ended flight and does so. One that another device deleted meanwhile just leaves
 * the list.
 *
 * @param {string} id the entry
 * @param {string} title its stop sequence
 * @param {() => void} onDone hears that the entry is gone
 */
export async function deleteEntry(id, title, onDone) {
    const sure = await showKrtConfirm(
        routeText('entry.delete.title'),
        routeText('entry.delete.text', title),
        routeText('delete'),
    );
    if (!sure) return;
    await routeFetch.write({
        method: 'DELETE',
        url: ownEntryUrl(id),
        successMessage: routeText('entry.delete.done'),
        errorMessage: routeText('entry.delete.failed'),
        submitter: false,
        onSuccess: onDone,
        reread: () => goneEntry(id),
        onError: (status, problem) => {
            const isGone = lossOf({ status, problem }) === 'gone';
            if (isGone) onDone();
            return isGone;
        },
    });
}
