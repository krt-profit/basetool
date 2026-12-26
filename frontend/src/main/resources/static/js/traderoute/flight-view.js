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
import { showFrontendErrorToast, showKrtConfirm } from '/js/kernel/toast.js';
import { adjustStep } from '/js/traderoute/flight-adjust.js';
import { replannedCard } from '/js/traderoute/flight-card.js';
import { conflictBanner } from '/js/traderoute/flight-conflict.js';
import { FlightEditor } from '/js/traderoute/flight-editor.js';
import { flightHead } from '/js/traderoute/flight-head.js';
import { flightHints } from '/js/traderoute/flight-hints.js';
import { legStep, nextStops } from '/js/traderoute/flight-leg.js';
import { FlightNews } from '/js/traderoute/flight-news.js';
import { appendBarrier, isTicked, openAt, placeOf } from '/js/traderoute/flight-state.js';
import { stopStep } from '/js/traderoute/flight-stop.js';
import { FlightTicks } from '/js/traderoute/flight-ticks.js';
import { FlightWriteBack } from '/js/traderoute/flight-write-back.js';
import { afterPress } from '/js/traderoute/route-drawing.js';
import { RouteRatings } from '/js/traderoute/route-ratings.js';
import { workingStatus } from '/js/traderoute/route-status.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { FlightEditorPorts } from '/js/traderoute/flight-editor.js' */
/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { Flight, FlightRights, FlightScene } from '/js/traderoute/flight-state.js' */
/** @import { FlightWriteBackPorts } from '/js/traderoute/flight-write-back.js' */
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
 * @property {Pick<FlightEditorPorts, 'fetch' | 'later' | 'cancel' | 'dialogs'>} edit what an edit of
 *     the route works with
 * @property {FlightWriteBackPorts} [stored] what storing its route works with, left out where it cannot be
 *     stored
 * @property {(entryId: string | null) => void} [onEnded] hears that the member ended the flight, with its
 *     entry in the history where it is known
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
        /** Whether the timeline shows in the place of the step. */
        this.adjusting = false;
        /** Whether the member is ending the flight here. */
        this.ending = false;
        krtHtml.set(
            host,
            krtHtml`<div class="flight-head" data-flight-head></div><div class="krt-modal-body flight-body" data-flight-body></div><div class="krt-modal-foot flight-foot" data-flight-foot></div>`,
        );
        /** Marks the stop at the top of the timeline after a redraw. */
        this.follow = bindStopIndex(host, this.part('body'));
        /** Draws the flight, after a press on it ended. */
        this.draw = afterPress(host, () => this.drawNow());
        this.ratings = new RouteRatings(host, ports.choices, ports.ratings, () => this.draw());
        this.news = new FlightNews();
        const draw = () => this.draw();
        const settled = (/** @type {FlightOutcome} */ outcome) => this.settled(outcome);
        this.ticks = new FlightTicks(ports.store, this.news, draw, settled);
        this.editor = new FlightEditor(ports.store, ports.choices, {
            ...ports.edit,
            news: this.news,
            draw,
            settled,
            failed: showFrontendErrorToast,
        });
        this.writeBack = ports.stored && new FlightWriteBack(ports.store, ports.stored, draw);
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
            adjust: () => this.adjust(true),
            adjusted: () => this.adjust(false),
            append: () => this.editor.act('insert', { stop: String(this.editor.openStop() + 1) }),
            finish: () => this.finish(),
            abandon: () => this.abandon(),
            again: () => this.editor.again(),
            drop: () => this.editor.drop(),
        };
        this.bind();
        this.unlisten = ports.store.listen(draw);
        this.draw();
    }

    /** Stops following the flight. */
    leave() {
        this.unlisten();
        this.editor.leave();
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
            const { flightAct = '', flightAbout, flightStore, routeEdit } = button?.dataset ?? {};
            this.actions[flightAct]?.(flightAbout);
            if (routeEdit) this.editor.act(routeEdit, button?.dataset);
            if (flightStore) void this.writeBack?.act(flightStore);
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
        if (this.settled(await this.ports.store.move(by))) this.showTop('#flight-step');
    }

    /**
     * Shows the timeline or the step from its top.
     *
     * @param {boolean} adjusting whether the timeline shows
     */
    adjust(adjusting) {
        this.adjusting = adjusting;
        if (adjusting) void this.writeBack?.find();
        this.draw();
        this.showTop(adjusting ? '#flight-adjust' : '#flight-step');
    }

    /**
     * Scrolls to the top and moves the focus to a heading.
     *
     * @param {string} heading finds the heading
     */
    showTop(heading) {
        this.part('body').scrollTop = 0;
        /** @type {HTMLElement | null} */ (this.host.querySelector(heading))?.focus();
    }

    /** Gives the flight up once the member confirms it. */
    async abandon() {
        const sure = await showKrtConfirm(
            routeText('flight.abandon.title'),
            routeText('flight.abandon.text'),
            routeText('flight.abandon'),
            routeText('flight.abandon.not'),
        );
        if (sure) await this.end('abandon');
    }

    /** Completes the flight, which the member confirms when loading jobs are left. */
    async finish() {
        const { loadingJobs = [] } = this.ports.store.flight ?? {};
        const open = loadingJobs.filter((job) => !isTicked(job)).length;
        const sure =
            open === 0 ||
            (await showKrtConfirm(
                routeText('flight.finish.title'),
                countText('flight.finish.text', open),
                routeText('flight.finish'),
            ));
        if (sure) await this.end('finish');
    }

    /**
     * Ends the flight and tells the surface.
     *
     * @param {'finish' | 'abandon'} how at its last stop, or before
     */
    async end(how) {
        this.ending = true;
        const outcome = await this.ports.store.end(how);
        this.ending = false;
        if (this.settled(outcome)) this.ports.onEnded?.(outcome.body?.historyEntryId ?? null);
    }

    /**
     * Describes what is drawn.
     *
     * @param {Flight} flight the flight
     * @returns {FlightScene} the flight with what the view knows
     */
    scene(flight) {
        const { choices, rights, fleet } = this.ports;
        const { ship, ratings, adjusting } = this;
        const { ticks: desk, editor: editing } = this;
        const { writeBack } = this;
        const stored = writeBack && { ways: writeBack.ways(), running: writeBack.storing };
        return { flight, choices, rights, fleet, ship, ratings, desk, editing, adjusting, stored };
    }

    /** Draws the flight. Once it ended, the last drawing stays until the surface closes the view. */
    drawNow() {
        const { flight } = this.ports.store;
        if (!flight) return;
        const scene = this.scene(flight);
        patchHtml(this.part('head'), flightHead(scene));
        patchHtml(this.part('body'), krtHtml`${this.edit(scene)}${this.content(scene)}`);
        // A tapped checkbox no longer follows its attribute.
        for (const box of this.host.querySelectorAll('[data-flight-tick]')) {
            /** @type {HTMLInputElement} */ (box).checked = box.hasAttribute('checked');
        }
        const foot = this.foot(scene);
        patchHtml(this.part('foot'), krtHtml`${foot}`);
        this.part('foot').hidden = foot.length === 0;
        this.ratings.follow(flight.route?.stops ?? []);
        this.follow();
    }

    /**
     * Renders what the member works on.
     *
     * @param {FlightScene} scene the flight
     * @returns {KrtHtml} the timeline, or the step with what follows it
     */
    content(scene) {
        const { flight, adjusting } = scene;
        const replanned = this.news.about(flight);
        const card = replanned && replannedCard(replanned, scene);
        if (adjusting) return adjustStep(scene, card);
        const step = placeOf(flight).onLeg ? legStep(scene) : stopStep(scene);
        return krtHtml`${step}${card}${flightHints(scene)}${nextStops(scene, this.all)}`;
    }

    /**
     * Renders the state of an edit.
     *
     * @param {FlightScene} scene the flight
     * @returns {KrtHtml | null} that it runs, why it was not applied, or null without one
     */
    edit({ flight, editing: { pending, refused } }) {
        if (pending) {
            const { markup } = workingStatus('edit.running');
            return krtHtml`<div class="alert alert-info route-status" role="status">${markup}</div>`;
        }
        return refused && conflictBanner(refused, flight);
    }

    /**
     * Renders the buttons that move the convoy, end the flight or leave the timeline.
     *
     * @param {FlightScene} scene the flight
     * @returns {KrtHtml[]} the buttons, none for a reader
     */
    foot({ flight, choices, rights, editing, adjusting }) {
        const { onLeg, stop, last } = placeOf(flight);
        const button = (
            /** @type {string} */ act,
            /** @type {string} */ look,
            /** @type {string} */ text,
            disabled = false,
        ) =>
            krtHtml`<button type="button" class="btn ${look}" data-flight-act="${act}"${
                disabled ? krtHtml` disabled` : ''
            }>${text}</button>`;
        if (adjusting) return [button('adjusted', 'btn--cta', routeText('flight.adjust.back'))];
        if (onLeg) {
            return rights.fly
                ? [
                      button('back', 'btn-ghost', routeText('flight.back')),
                      button('on', 'btn--cta', routeText('flight.arrived')),
                  ]
                : [];
        }
        const abandon = rights.abandon
            ? [button('abandon', 'btn-quiet-danger', routeText('flight.abandon'))]
            : [];
        if (!rights.fly) return abandon;
        if (last) {
            const barred =
                editing.pending !== null ||
                appendBarrier(flight, choices.limits.routeStops) !== null;
            return [
                ...abandon,
                button('append', 'btn-outline', routeText('flight.append'), barred),
                button('finish', 'btn--cta', routeText('flight.finish')),
            ];
        }
        const open = openAt(flight, stop);
        const done = open > 0 ? routeText('flight.done.open', open) : routeText('flight.done');
        return [...abandon, button('on', 'btn--cta', done)];
    }
}
