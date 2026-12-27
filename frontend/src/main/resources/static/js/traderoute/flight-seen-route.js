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

/**
 * The route of a flight as the member saw it. What they ask for in a control or a dialog is written on
 * exactly that state, so the server refuses it once the flight changed (REQ-TRADE-158).
 */

import {
    inserting,
    marking,
    moving,
    pinning,
    removing,
    replanning,
    taking,
    unmarking,
} from '/js/traderoute/flight-intents.js';
import { basisOf, requestOf } from '/js/traderoute/flight-request.js';
import { placeOf } from '/js/traderoute/flight-state.js';

/** @import { FlightEditor } from '/js/traderoute/flight-editor.js' */
/** @import { TakenTrade } from '/js/traderoute/flight-intents.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { DialogEditor } from '/js/traderoute/route-edit-dialogs.js' */
/** @import { EditBody } from '/js/traderoute/route-editor.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/**
 * Edits one state of a flight.
 *
 * @implements {DialogEditor}
 */
export class SeenRoute {
    /**
     * @param {FlightEditor} editor runs the edits
     * @param {Flight} flight the state
     */
    constructor(editor, flight) {
        this.editor = editor;
        this.flight = flight;
        this.choices = editor.choices;
    }

    /** @returns {ApiDto<'TradeRoute'>} the route */
    route() {
        return this.flight.route ?? {};
    }

    /**
     * Lets a dialog act for this state whatever shows by then: the server refuses what no longer fits it.
     *
     * @returns {() => boolean} always true
     */
    held() {
        return () => true;
    }

    /** @returns {ApiDto<'TradeRoute'>[]} the plans that tell where a sold commodity was bought */
    earlier() {
        return [this.route()];
    }

    /** @returns {RouteDraft} the request for what follows */
    request() {
        return requestOf(this.flight);
    }

    /** @returns {ApiDto<'RouteJobShip'>[]} the ships */
    ships() {
        return this.flight.ships ?? [];
    }

    /** @returns {number} the first stop whose cargo can still change */
    openStop() {
        return placeOf(this.flight).target;
    }

    /**
     * Names the terminal of a stop.
     *
     * @param {number} stop its position
     * @returns {string} the name
     */
    nameOf(stop) {
        return this.route().stops?.[stop]?.terminalName ?? '';
    }

    /** @returns {{ edit: EditBody }} the flight as a base */
    basis() {
        return { edit: basisOf(this.flight) };
    }

    /**
     * Does what an edit button asks for.
     *
     * @param {string} action the action
     * @param {{ stop?: string, commodity?: string, side?: string }} [about] the trade of an action that
     *     is about one
     */
    act(action, { stop, commodity = '', side } = {}) {
        const { editor, flight } = this;
        /** @type {TradeAtStop} */
        const trade = {
            stop: Number(stop),
            commodityId: commodity,
            side: side === 'SALE' ? 'SALE' : 'PURCHASE',
        };
        const { dialogs } = editor.ports;
        /** @type {Record<string, () => unknown>} */
        const actions = {
            replan: () => editor.run(replanning('replanned'), flight),
            check: () => editor.run(replanning('checked'), flight),
            optimise: () => editor.run(replanning('optimised', 'optimise'), flight),
            undo: () => editor.walk('undo', flight),
            redo: () => editor.walk('redo', flight),
            pin: () => editor.run(pinning(flight, trade.stop), flight),
            up: () => editor.run(moving(flight, trade.stop, -1), flight),
            down: () => editor.run(moving(flight, trade.stop, 1), flight),
            remove: () => editor.run(removing(flight, trade.stop), flight),
            insert: () => dialogs.insertStop(this, trade.stop),
            ships: () => editor.takeShips(flight),
            mark: () => dialogs.markTrade(this, trade),
            alternatives: () => dialogs.otherWay(this, trade),
            unmark: () => editor.mark(unmarking(flight, trade), flight),
        };
        actions[action]?.();
    }

    /**
     * Marks what a terminal has no more of or does not want any more. The plan stays until the member
     * asks for another one, and what they ask for next is about the marked route.
     *
     * @param {TradeAtStop} trade the trade
     * @param {number} remainingScu how much is left for all ships together
     * @returns {Promise<boolean>} whether the mark counts
     */
    async mark(trade, remainingScu) {
        const { editor, flight } = this;
        const marked = await editor.mark(marking(flight, trade, remainingScu), flight);
        if (marked) this.flight = marked;
        return marked !== null;
    }

    /**
     * Adds alternatives to the plan.
     *
     * @param {TakenTrade[]} taken the alternatives
     * @param {string} about the names of their commodities
     * @returns {Promise<boolean>} settles once the edit ended: whether it was applied
     */
    addTrades(taken, about) {
        return this.editor.run(taking(this.flight, taken, about), this.flight);
    }

    /**
     * Adds a stop.
     *
     * @param {number} position where it goes
     * @param {{ id: string, name: string }} terminal its terminal
     * @param {'inserted' | 'appended'} what whether it follows the last stop
     * @param {boolean} hold whether the earlier cargo stays
     * @returns {Promise<boolean>} settles once the edit ended: whether it was applied
     */
    insert(position, terminal, what, hold) {
        const { editor, flight } = this;
        return editor.run(inserting(flight, position, terminal, what, hold), flight);
    }
}
