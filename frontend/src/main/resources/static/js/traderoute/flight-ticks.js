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

import { traded } from '/js/traderoute/flight-amounts.js';
import { isTicked } from '/js/traderoute/flight-state.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Tick } from '/js/traderoute/flight-aims.js' */
/** @import { FlightNews } from '/js/traderoute/flight-news.js' */
/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */

/**
 * The open form of a loading job. It ticks the job as it showed when the form opened.
 *
 * @typedef {object} ValuesForm
 * @property {Flight} flight the flight
 * @property {LoadingJob} job the job
 * @property {string} scu the entered quantity
 * @property {string} price the entered price
 */

/**
 * Finds a loading job.
 *
 * @param {Flight | null} flight the flight
 * @param {string | undefined} id the job
 * @returns {LoadingJob | undefined} the job, undefined where the flight has none with the id
 */
const jobOf = (flight, id) => flight?.loadingJobs?.find((job) => job.id === id);

/**
 * Opens the form of a loading job.
 *
 * @param {Flight} flight the flight
 * @param {LoadingJob} job the job
 * @returns {ValuesForm} the form with what was traded, or what is planned
 */
function formOf(flight, job) {
    const ticked = isTicked(job);
    return {
        flight,
        job,
        scu: String((ticked ? job.actualScu : job.plannedScu) ?? 0),
        price: String((ticked ? job.actualPrice : job.plannedPrice) ?? 0),
    };
}

/**
 * Says what a tick stated.
 *
 * @param {LoadingJob} job the job as it showed before
 * @param {Tick} tick the tick
 * @returns {string} the job with what was traded and planned, or that its tick was taken back
 */
function tickText({ side, commodityName = '', plannedScu, plannedPrice }, tick) {
    const what = `${routeText(`side.${side}`)} ${commodityName}`;
    if (!tick.ticked) return routeText('flight.card.unticked', what);
    const actual = traded('flight.job.actual', tick.scu, tick.price);
    return `${what}: ${actual} ${traded('flight.job.instead', plannedScu, plannedPrice)}`;
}

/** Ticks the loading jobs of a flight. */
export class FlightTicks {
    /**
     * @param {FlightStore} store holds the flight
     * @param {FlightNews} news hears of a new plan of the rest
     * @param {() => void} draw draws the flight again
     * @param {(outcome: FlightOutcome) => boolean} settled takes the end of a write and tells whether
     *     it counts
     */
    constructor(store, news, draw, settled) {
        this.store = store;
        this.news = news;
        this.draw = draw;
        this.settled = settled;
        /** @type {Map<string, boolean>} */
        this.pending = new Map();
        this.form = /** @type {ValuesForm | null} */ (null);
    }

    /**
     * Ticks a job with what is planned, or takes its tick back.
     *
     * @param {Flight} flight the flight as the member saw it
     * @param {string} id the job
     * @param {boolean} ticked how the member left its box
     */
    async toggle(flight, id, ticked) {
        const job = jobOf(flight, id);
        if (!job || isTicked(job) === ticked) {
            this.draw();
            return;
        }
        await this.send(
            flight,
            job,
            ticked
                ? { ticked, scu: job.plannedScu ?? 0, price: Number(job.plannedPrice) }
                : { ticked },
        );
    }

    /**
     * Sends a tick. A job whose last tick is still under way takes no further one.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {LoadingJob} job the job as they saw it
     * @param {Tick} tick what they state
     * @returns {Promise<boolean>} whether it counts
     */
    async send(seen, job, tick) {
        const { id = '' } = job;
        if (this.pending.has(id)) {
            this.draw();
            return false;
        }
        this.pending.set(id, tick.ticked);
        this.draw();
        const outcome = await this.store.tick(seen, job, tick);
        this.pending.delete(id);
        /** @type {Flight | undefined} */
        const flight = outcome.body;
        if (outcome.ok) {
            this.tell(job, tick, flight);
            if (this.form?.job.id === id) this.form = null;
        }
        return this.settled(outcome);
    }

    /**
     * Tells of the new plan a tick brought about.
     *
     * @param {LoadingJob} job the job as it showed before
     * @param {Tick} tick the tick
     * @param {Flight | undefined} flight the flight after it
     */
    tell(job, tick, flight) {
        if (!flight?.change) {
            this.news.tell(null);
            return;
        }
        const { side, stop = 0, commodityId = '', plannedScu = 0 } = job;
        this.news.tell({
            flight,
            what: tickText(job, tick),
            change: flight.change,
            ticked: tick.ticked,
            short:
                side === 'PURCHASE' && tick.ticked && tick.scu < plannedScu
                    ? { stop, commodityId, side }
                    : undefined,
        });
    }

    /**
     * Opens the form of a job, or closes the open one.
     *
     * @param {Flight} flight the flight as the member saw it
     * @param {string | undefined} id the job
     */
    switchForm(flight, id) {
        const job = jobOf(flight, id);
        this.form = !job || this.form?.job.id === id ? null : formOf(flight, job);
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
        const { flight, job } = form;
        const counts = await this.send(flight, job, {
            ticked: true,
            scu: Number(form.scu),
            price: Number(form.price),
        });
        // The member has seen the current state by now, so the next press is about that one.
        const now = this.store.flight;
        const current = jobOf(now, job.id);
        if (counts || this.form !== form || !now || !current) return;
        form.flight = now;
        form.job = current;
    }
}
