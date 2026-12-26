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
 * The view of a running flight. It draws into any element and takes what the member may do from
 * outside, so every surface that shows a flight uses the same one (REQ-TRADE-155).
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';
import { replannedCard } from '/js/traderoute/flight-card.js';
import { flightHead } from '/js/traderoute/flight-head.js';
import { legStep, nextStops } from '/js/traderoute/flight-leg.js';
import { openAt, placeOf } from '/js/traderoute/flight-state.js';
import { stopStep } from '/js/traderoute/flight-stop.js';
import { FlightTicks } from '/js/traderoute/flight-ticks.js';
import { afterPress } from '/js/traderoute/route-drawing.js';
import { RouteRatings } from '/js/traderoute/route-ratings.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { Flight, FlightRights, FlightScene } from '/js/traderoute/flight-state.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteRatingPorts } from '/js/traderoute/route-ratings.js' */
/** @import { PlannedShip } from '/js/traderoute/route-timeline.js' */

/**
 * What the view works with.
 *
 * @typedef {object} FlightViewPorts
 * @property {FlightStore} store holds the flight
 * @property {RouteChoices} choices the choices, which know the terminals and commodities
 * @property {FlightRights} rights what the member may do
 * @property {RouteRatingPorts} ratings reads and takes the member's reports
 * @property {number} [ship] the ship whose share shows first, the whole convoy when left out
 * @property {PlannedShip[]} [fleet] the names of its ships, left out where the choices name them
 */

/**
 * Says why a write did not count.
 *
 * @param {FlightOutcome} outcome how it ended
 * @returns {string} the reason of the server, or what the page knows itself
 */
export function outcomeText({ reason, message }) {
    return (reason === 'refused' && message) || routeText(`flight.not.${reason}`);
}

/** Shows a flight and does what its buttons ask for. */
export class FlightView {
    /**
     * @param {HTMLElement} host the element the flight is drawn into
     * @param {FlightViewPorts} ports what the view works with
     */
    constructor(host, ports) {
        this.host = host;
        this.ports = ports;
        this.ship = /** @type {number | null} */ (ports.ship ?? null);
        /** Whether every following stop shows. */
        this.all = false;
        krtHtml.set(
            host,
            krtHtml`<div class="flight-head" data-flight-head></div><div class="krt-modal-body flight-body" data-flight-body></div><div class="krt-modal-foot flight-foot" data-flight-foot></div>`,
        );
        /** Draws the flight, after a press on it ended. */
        this.draw = afterPress(host, () => this.drawNow());
        this.ratings = new RouteRatings(host, ports.choices, ports.ratings, () => this.draw());
        this.ticks = new FlightTicks(
            ports.store,
            () => this.draw(),
            (outcome) => this.settled(outcome),
        );
        /**
         * What the buttons do, given the id of the loading job a button is about.
         *
         * @type {Record<string, (about?: string) => unknown>}
         */
        this.actions = {
            next: () => {
                this.all = !this.all;
                this.draw();
            },
            back: () => this.move(-1),
            on: () => this.move(1),
            values: (about) => this.ticks.switchForm(about),
            abandon: () => this.abandon(),
        };
        this.bind();
        this.leave = ports.store.listen(() => this.draw());
        this.draw();
    }

    /**
     * Finds a part of the view.
     *
     * @param {'head' | 'body' | 'foot'} name its name
     * @returns {HTMLElement} the part
     */
    part(name) {
        return /** @type {HTMLElement} */ (this.host.querySelector(`[data-flight-${name}]`));
    }

    /** Hears the buttons, the checkboxes, the entered values and the choice of a ship. */
    bind() {
        this.host.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { flightAct = '', flightAbout } = button?.dataset ?? {};
            this.actions[flightAct]?.(flightAbout);
        });
        this.host.addEventListener('change', (event) => {
            const field = /** @type {HTMLInputElement | HTMLSelectElement} */ (event.target);
            const { flightTick } = field.dataset;
            if (flightTick) void this.ticks.toggle(flightTick);
            if (!field.hasAttribute('data-flight-ship')) return;
            this.ship = field.value === '' ? null : Number(field.value);
            this.draw();
        });
        this.host.addEventListener('input', (event) => {
            const field = /** @type {HTMLInputElement} */ (event.target);
            const { flightValue } = field.dataset;
            if (flightValue === 'scu' || flightValue === 'price') {
                this.ticks.enter(flightValue, field.value);
            }
        });
        this.host.addEventListener('submit', (event) => {
            const form = /** @type {HTMLElement} */ (event.target);
            if (!form.hasAttribute('data-flight-values')) return;
            event.preventDefault();
            void this.ticks.submit();
        });
    }

    /**
     * Says why a write did not count and draws the flight as it is.
     *
     * @param {FlightOutcome} outcome how the write ended
     * @returns {boolean} whether it counts
     */
    settled(outcome) {
        if (!outcome.ok) showFrontendErrorToast(outcomeText(outcome));
        this.draw();
        return outcome.ok;
    }

    /**
     * Moves the convoy and shows the new step from its top.
     *
     * @param {1 | -1} by on, or back from a leg
     */
    async move(by) {
        if (!this.settled(await this.ports.store.move(by))) return;
        this.part('body').scrollTop = 0;
        /** @type {HTMLElement | null} */ (this.host.querySelector('#flight-step'))?.focus();
    }

    /** Gives the flight up once the member confirms it. */
    async abandon() {
        const sure = await showKrtConfirm(
            routeText('flight.abandon.title'),
            routeText('flight.abandon.text'),
            routeText('flight.abandon'),
            routeText('flight.abandon.not'),
        );
        if (!sure) return;
        if (this.settled(await this.ports.store.end('abandon'))) {
            showFrontendSuccessToast(routeText('flight.abandoned'));
        }
    }

    /**
     * Describes what is drawn.
     *
     * @param {Flight} flight the flight
     * @returns {FlightScene} the flight with what the view knows
     */
    scene(flight) {
        const { choices, rights, fleet } = this.ports;
        const { ship, ratings } = this;
        const { pending, form } = this.ticks;
        const desk = { pending, form, replanned: this.ticks.explained(flight) };
        return { flight, choices, rights, fleet, ship, ratings, desk };
    }

    /** Draws the flight. Once it ended, the last drawing stays until the surface closes the view. */
    drawNow() {
        const { flight } = this.ports.store;
        if (!flight) return;
        const scene = this.scene(flight);
        const { onLeg } = placeOf(flight);
        patchHtml(this.part('head'), flightHead(scene));
        patchHtml(
            this.part('body'),
            krtHtml`${onLeg ? legStep(scene) : stopStep(scene)}${
                scene.desk.replanned ? replannedCard(scene.desk.replanned, scene) : ''
            }${nextStops(scene, this.all)}`,
        );
        // A tapped checkbox no longer follows its attribute.
        for (const box of this.host.querySelectorAll('[data-flight-tick]')) {
            /** @type {HTMLInputElement} */ (box).checked = box.hasAttribute('checked');
        }
        const foot = this.foot(scene);
        patchHtml(this.part('foot'), krtHtml`${foot}`);
        this.part('foot').hidden = foot.length === 0;
        this.ratings.follow(flight.route?.stops ?? []);
    }

    /**
     * Renders the buttons that move the convoy or give the flight up.
     *
     * @param {FlightScene} scene the flight
     * @returns {KrtHtml[]} the buttons, none for a reader
     */
    foot({ flight, rights }) {
        const { onLeg, stop, last } = placeOf(flight);
        const button = (
            /** @type {string} */ act,
            /** @type {string} */ look,
            /** @type {string} */ text,
        ) =>
            krtHtml`<button type="button" class="btn ${look}" data-flight-act="${act}">${text}</button>`;
        if (onLeg) {
            return rights.fly
                ? [
                      button('back', 'btn-ghost', routeText('flight.back')),
                      button('on', 'btn--cta', routeText('flight.arrived')),
                  ]
                : [];
        }
        const open = openAt(flight, stop);
        const done = open > 0 ? routeText('flight.done.open', open) : routeText('flight.done');
        return [
            ...(rights.abandon
                ? [button('abandon', 'btn-quiet-danger', routeText('flight.abandon'))]
                : []),
            ...(rights.fly && !last ? [button('on', 'btn--cta', done)] : []),
        ];
    }
}
