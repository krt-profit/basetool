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

/** Ticks the loading jobs of a flight and keeps what the member is entering (REQ-TRADE-156). */

import { isTicked, placeOf } from '/js/traderoute/flight-state.js';

/** @import { FlightOutcome, FlightStore, Tick } from '/js/traderoute/flight-store.js' */
/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */

/**
 * The open form of a loading job. It ticks the job as it showed when the form opened.
 *
 * @typedef {object} ValuesForm
 * @property {LoadingJob} job the job
 * @property {string} scu the entered quantity
 * @property {string} price the entered price
 */

/**
 * A tick after which the rest of the route was planned anew.
 *
 * @typedef {object} Replanned
 * @property {LoadingJob} job the job as it showed before the tick
 * @property {Tick} tick what the member stated
 * @property {Flight} flight the flight with the new plan
 * @property {ApiDto<'TradeRouteChange'>} change what the new plan changed
 */

/**
 * What the drawing of a stop shows of the member's entries.
 *
 * @typedef {object} TickDesk
 * @property {ReadonlyMap<string, boolean>} pending the jobs whose tick is under way, with the state
 *     the member wants
 * @property {ValuesForm | null} form the open form
 * @property {Replanned | null} replanned the tick that planned the rest anew last
 */

/**
 * Opens the form of a loading job.
 *
 * @param {LoadingJob} job the job
 * @returns {ValuesForm} the form with what was traded, or what is planned
 */
function formOf(job) {
    const ticked = isTicked(job);
    return {
        job,
        scu: String((ticked ? job.actualScu : job.plannedScu) ?? 0),
        price: String((ticked ? job.actualPrice : job.plannedPrice) ?? 0),
    };
}

/** Ticks the loading jobs of a flight. */
export class FlightTicks {
    /**
     * @param {FlightStore} store holds the flight
     * @param {() => void} draw draws the flight again
     * @param {(outcome: FlightOutcome) => boolean} settled takes the end of a write and tells whether
     *     it counts
     */
    constructor(store, draw, settled) {
        this.store = store;
        this.draw = draw;
        this.settled = settled;
        /** @type {Map<string, boolean>} */
        this.pending = new Map();
        this.form = /** @type {ValuesForm | null} */ (null);
        this.replanned = /** @type {Replanned | null} */ (null);
    }

    /**
     * Finds a loading job of the flight.
     *
     * @param {string | undefined} id its id
     * @returns {LoadingJob | undefined} the job as it shows
     */
    job(id) {
        return this.store.flight?.loadingJobs?.find((job) => job.id === id);
    }

    /**
     * Ticks a job with what is planned, or takes its tick back.
     *
     * @param {string | undefined} id the job
     */
    async toggle(id) {
        const job = this.job(id);
        if (!job) return;
        await this.send(
            job,
            isTicked(job)
                ? { ticked: false }
                : { ticked: true, scu: job.plannedScu ?? 0, price: Number(job.plannedPrice) },
        );
    }

    /**
     * Sends a tick. A job whose last tick is still under way takes no further one.
     *
     * @param {LoadingJob} job the job as the member saw it
     * @param {Tick} tick what they state
     * @returns {Promise<boolean>} whether it counts
     */
    async send(job, tick) {
        const { id = '' } = job;
        if (this.pending.has(id)) {
            this.draw();
            return false;
        }
        this.pending.set(id, tick.ticked);
        this.draw();
        const outcome = await this.store.tick(job, tick);
        this.pending.delete(id);
        /** @type {Flight | undefined} */
        const flight = outcome.body;
        if (outcome.ok) {
            this.replanned = flight?.change ? { job, tick, flight, change: flight.change } : null;
            if (this.form?.job.id === id) this.form = null;
        }
        return this.settled(outcome);
    }

    /**
     * Opens the form of a job, or closes the open one.
     *
     * @param {string | undefined} id the job
     */
    switchForm(id) {
        const job = this.job(id);
        this.form = !job || this.form?.job.id === id ? null : formOf(job);
        this.draw();
    }

    /**
     * Keeps what the member enters.
     *
     * @param {'scu' | 'price'} name the field
     * @param {string} value its value
     */
    enter(name, value) {
        if (this.form) this.form[name] = value;
    }

    /** Ticks the job of the form with the entered values. A refused form stays open. */
    async submit() {
        const { form } = this;
        if (!form || form.scu === '' || form.price === '') return;
        const { job } = form;
        const counts = await this.send(job, {
            ticked: true,
            scu: Number(form.scu),
            price: Number(form.price),
        });
        // The member has seen the current state by now, so the next press is about that one.
        if (!counts && this.form === form) form.job = this.job(job.id) ?? job;
    }

    /**
     * Finds the tick whose new plan is still the one in force at the stop of the convoy.
     *
     * @param {Flight} flight the flight as it shows
     * @returns {Replanned | null} the tick, or null once the route or the place changed
     */
    explained(flight) {
        const { replanned } = this;
        const same =
            replanned?.flight.id === flight.id &&
            replanned?.flight.routeCounter === flight.routeCounter &&
            replanned?.flight.step === flight.step &&
            !placeOf(flight).onLeg;
        return same ? replanned : null;
    }
}
