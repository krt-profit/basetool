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

/** The edit steps of one tab of the planner, with undo and redo (REQ-TRADE-049). */

import { draftOf } from '/js/traderoute/route-request.js';

/** @import { RouteJob } from '/js/traderoute/route-job.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/**
 * A change of the route.
 *
 * @typedef {object} EditStep
 * @property {RouteJob | null} job the edit's ended job, or null for the computed route
 * @property {number} index the position of the step's route in the result of its job
 * @property {RouteDraft | null} asked the request the step's route answers
 * @property {string} what the name of the step's text
 * @property {string} [about] what the text is filled with
 * @property {'replan' | 'keep' | 'hold' | 'none'} how how the cargo came about
 */

/** What an edit is numbered, kept and taken back by. */
export class RouteHistory {
    /** @param {number} limit the most steps to keep */
    constructor(limit) {
        this.limit = limit;
        /**
         * The kept steps. Once older ones dropped out, the first is the oldest state undo reaches.
         *
         * @type {EditStep[]}
         */
        this.steps = [];
        /** How many steps dropped out. */
        this.dropped = 0;
        /** The number of the shown step, 0 for the computed route. */
        this.at = 0;
    }

    /**
     * Reads a history back.
     *
     * @param {any} stored what a history was written as
     * @param {number} limit the most steps to keep
     * @returns {RouteHistory} the history, an empty one for anything else
     */
    static from(stored, limit) {
        const history = new RouteHistory(limit);
        if (!Array.isArray(stored?.steps)) return history;
        history.steps = stored.steps;
        for (const step of history.steps) {
            if (step.asked) step.asked = draftOf(step.asked);
        }
        history.dropped = Number(stored.dropped) || 0;
        history.at = Math.min(Number(stored.at) || 0, history.length);
        return history;
    }

    /** @returns {object} what is stored */
    toJSON() {
        return { steps: this.steps, dropped: this.dropped, at: this.at };
    }

    /** @returns {number} how many steps were made, the dropped ones counted */
    get length() {
        return this.dropped + this.steps.length;
    }

    /** @returns {EditStep | null} the shown step, or null at the computed route */
    current() {
        return this.steps[this.at - this.dropped - 1] ?? null;
    }

    /**
     * Finds the job whose plan the shown step changed.
     *
     * @param {RouteJob | null} computed the job of the unedited route
     * @returns {RouteJob | null} the previous job, or null when no earlier state is kept
     */
    previousJob(computed) {
        if (!this.canUndo()) return null;
        return this.steps[this.at - this.dropped - 2]?.job ?? computed;
    }

    /** @returns {boolean} whether the oldest step dropped out with the last one */
    hasForgotten() {
        return this.dropped > 0 && this.at === this.length;
    }

    /** @returns {boolean} whether the shown route differs from the computed one */
    isEdited() {
        return Boolean(this.current()?.job);
    }

    /** @returns {boolean} whether an earlier state is kept */
    canUndo() {
        return this.at > (this.dropped === 0 ? 0 : this.dropped + 1);
    }

    /** @returns {boolean} whether a later state is kept */
    canRedo() {
        return this.at < this.length;
    }

    /**
     * Adds a step after the shown one; the undone steps are gone.
     *
     * @param {EditStep} step the step
     */
    add(step) {
        this.steps = [...this.steps.slice(0, this.at - this.dropped), step];
        if (this.steps.length > this.limit) {
            this.steps.shift();
            this.dropped += 1;
        }
        this.at = this.length;
    }

    /** Shows the state before the shown one. */
    undo() {
        if (this.canUndo()) this.at -= 1;
    }

    /** Shows the state after the shown one. */
    redo() {
        if (this.canRedo()) this.at += 1;
    }
}
