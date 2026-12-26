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

/** The dialogs that edit a route, one pair per page for every route it shows (REQ-TRADE-053, REQ-TRADE-059). */

import { MarkDialog } from '/js/traderoute/route-mark-dialog.js';
import { StopDialog } from '/js/traderoute/route-stop-dialog.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { EditBody, Route } from '/js/traderoute/route-editor.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/**
 * What the dialogs need of the editor of a route.
 *
 * @typedef {object} DialogEditor
 * @property {RouteChoices} choices the choices
 * @property {() => Route} route the shown route
 * @property {() => () => boolean} held remembers the shown route for a dialog, which gets told whether
 *     it may still act for that one
 * @property {() => Route[]} earlier the plans that tell where a sold commodity was bought
 * @property {() => RouteDraft} request the request the route answers
 * @property {() => { plannedScu?: number }[]} ships the ships that fly it
 * @property {() => number} openStop the position of the first stop whose cargo can still change
 * @property {(stop: number) => string} nameOf names the terminal of a stop
 * @property {() => { edit: EditBody, renewed?: EditBody }} basis names the route for a job, and
 *     without its base where that can expire
 * @property {(trade: TradeAtStop, remainingScu: number) => Promise<boolean>} mark marks a trade and
 *     tells whether the mark counts
 * @property {(action: string) => void} act does what an edit button asks for
 * @property {(taken: ApiDto<'RouteTakenTrade'>[], about: string) => unknown} addTrades adds alternatives, whose
 *     commodities the text names, to the plan
 * @property {(position: number, terminal: { id: string, name: string }, what: 'inserted' | 'appended',
 *     hold: boolean) => unknown} insert adds a stop
 * @property {() => Promise<unknown>} [renew] plans the cargo anew without a base that expired
 */

/** The dialogs, once one was asked for. */
let dialogs = /** @type {{ stop: StopDialog, mark: MarkDialog } | null} */ (null);

/**
 * Finds the dialogs and hands them the route they edit.
 *
 * @param {DialogEditor} editor edits the route
 * @returns {{ stop: StopDialog, mark: MarkDialog }} the dialogs
 */
function dialogsOf(editor) {
    if (!dialogs) {
        const ports = {
            fetch: routeFetch,
            later: (/** @type {() => void} */ run, /** @type {number} */ delay) =>
                window.setTimeout(run, delay),
            cancel: (/** @type {number} */ handle) => window.clearTimeout(handle),
        };
        const stop = new StopDialog(editor, { ...ports, storage: () => window.sessionStorage });
        const mark = new MarkDialog(editor, ports, (position, commodityId) =>
            stop.open(position, commodityId),
        );
        dialogs = { stop, mark };
    }
    dialogs.stop.editor = editor;
    dialogs.mark.editor = editor;
    return dialogs;
}

/** Opens the dialogs for a route. */
export const editDialogs = {
    /**
     * Lets the member choose a terminal for a further stop.
     *
     * @param {DialogEditor} editor edits the route
     * @param {number} position where the stop goes
     */
    insertStop: (editor, position) => dialogsOf(editor).stop.open(position),
    /**
     * Asks how much of a trade is left.
     *
     * @param {DialogEditor} editor edits the route
     * @param {TradeAtStop} trade the trade
     */
    markTrade: (editor, trade) => dialogsOf(editor).mark.open(trade),
    /**
     * Offers another way for a marked trade.
     *
     * @param {DialogEditor} editor edits the route
     * @param {TradeAtStop} trade the trade
     */
    otherWay: (editor, trade) => dialogsOf(editor).mark.offer(trade),
};
