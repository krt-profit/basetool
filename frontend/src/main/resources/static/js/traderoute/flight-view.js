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
import { flightDemand, flightHints } from '/js/traderoute/flight-hints.js';
import { legStep, nextStops } from '/js/traderoute/flight-leg.js';
import { FlightNews } from '/js/traderoute/flight-news.js';
import { outcomeText } from '/js/traderoute/flight-outcome.js';
import { FlightPace } from '/js/traderoute/flight-pace.js';
import { FlightNotices } from '/js/traderoute/flight-notices.js';
import { appendBarrier, isTicked, openAt, placeOf } from '/js/traderoute/flight-state.js';
import { stopStep } from '/js/traderoute/flight-stop.js';
import { flightKey } from '/js/traderoute/flight-text.js';
import { FlightTicks } from '/js/traderoute/flight-ticks.js';
import { FlightWriteBack } from '/js/traderoute/flight-write-back.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { keepFocus } from '/js/traderoute/route-focus.js';
import { mapsPlace, RouteMaps } from '/js/traderoute/route-maps.js';
import { RouteRatings } from '/js/traderoute/route-ratings.js';
import { switchedOffStatus, workingStatus } from '/js/traderoute/route-status.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { FlightEdit, FlightEditorPorts } from '/js/traderoute/flight-editor.js' */
/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { Flight, FlightRights, FlightScene } from '/js/traderoute/flight-state.js' */
/** @import { FlightWriteBackPorts } from '/js/traderoute/flight-write-back.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteRatingPorts } from '/js/traderoute/route-ratings.js' */
/** @import { PlannedShip } from '/js/traderoute/route-timeline.js' */

/** @typedef {'on' | 'back' | 'finish' | 'abandon' | 'append' | 'adjusted'} FootAct what a button does */

/**
 * A button of the foot.
 *
 * @typedef {object} FootButton
 * @property {FootAct} act what it does
 * @property {string} look how it looks
 * @property {string} text what it says
 * @property {boolean} [barred] whether it is not possible here
 */

/**
 * What the view works with.
 *
 * @typedef {object} FlightViewPorts
 * @property {FlightStore} store holds the flight
 * @property {RouteChoices} choices the choices, which know the terminals and commodities
 * @property {(flight: Flight) => FlightRights} rights tells what the member may do with a flight
 * @property {RouteRatingPorts} ratings reads and takes the member's reports
 * @property {Pick<FlightEditorPorts, 'fetch' | 'later' | 'cancel' | 'dialogs'>} edit what an edit of
 *     the route works with
 * @property {FlightWriteBackPorts} [stored] what storing its route works with, left out where it cannot be
 *     stored
 * @property {(flight: Flight, system: string | null) => string} [onMap] names the address of the starmap
 *     with the flight, at a star system or where the flight opens by itself, left out over the map
 * @property {(flight: Flight, entryId: string | null) => void} [onEnded] hears that the member ended the
 *     flight, with its entry in the history where it is known
 * @property {number} [ship] the ship whose share shows first, the whole convoy when left out
 * @property {PlannedShip[]} [fleet] the names of its ships, left out where the choices name them
 */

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
        /** The flight as it was drawn last, which every control is about. */
        this.drawn = /** @type {Flight | null} */ (null);
        /** Finds the heading the next drawing shows from its top. */
        this.top = /** @type {'#flight-step' | '#flight-adjust' | null} */ (null);
        /** The edit whose banner came into view. */
        this.warned = /** @type {FlightEdit | null} */ (null);
        krtHtml.set(
            host,
            krtHtml`<div class="visually-hidden" role="status" data-flight-said></div><div class="flight-scroll" data-flight-scroll><div class="flight-head" data-flight-head></div><div class="krt-modal-body flight-body" data-flight-body></div></div><div class="flight-notice" role="alert" data-flight-notice></div><div class="krt-modal-foot flight-foot" data-flight-foot></div>`,
        );
        /** Marks the stop at the top of the timeline after a redraw. */
        this.follow = bindStopIndex(host, [this.part('body'), this.part('scroll')]);
        /** Draws the flight, after a press on it ended. */
        this.draw = heldDraw(host, () => this.drawNow());
        /** @type {FlightPace<FootAct>} */
        this.pace = new FlightPace(ports.edit, () => this.draw());
        this.ratings = new RouteRatings(host, ports.choices, ports.ratings, () => this.draw());
        const { onMap } = ports;
        this.maps =
            onMap &&
            new RouteMaps(this.part('body'), {
                href: (system) => onMap(/** @type {Flight} */ (this.drawn), system),
            });
        this.news = new FlightNews();
        this.notices = new FlightNotices(ports.store);
        const draw = () => this.draw();
        const settled = (/** @type {FlightOutcome} */ outcome) => this.settled(outcome);
        this.ticks = new FlightTicks(ports.store, this.news, draw, settled);
        this.editor = new FlightEditor(ports.store, ports.choices, {
            ...ports.edit,
            news: this.news,
            started: () => {
                this.notices.forget('flight');
                this.draw();
            },
            draw,
            settled,
            failed: (text) => this.say(text),
        });
        this.writeBack =
            ports.stored && new FlightWriteBack(ports.store, ports.stored, this.notices, draw);
        /**
         * What the buttons do, given the flight as it was drawn and the id of the loading job a button is
         * about.
         *
         * @type {Record<string, (flight: Flight, about?: string) => unknown>}
         */
        this.actions = {
            next: () => {
                this.all = !this.all;
                this.draw();
            },
            back: (flight) => this.move(flight, -1),
            on: (flight) => this.move(flight, 1),
            values: (flight, about) => this.ticks.switchForm(flight, about),
            adjust: (flight) => {
                void this.writeBack?.find(flight);
                this.adjust(true);
            },
            adjusted: () => this.adjust(false),
            append: (flight) =>
                this.editor.act(flight, 'insert', { stop: String(placeOf(flight).target + 1) }),
            finish: (flight) => this.finish(flight),
            abandon: (flight) => this.abandon(flight),
            again: (flight) => this.editor.again(flight),
            drop: () => this.editor.drop(),
            noted: (_flight, about) => {
                this.notices.forget(about);
                this.draw();
            },
        };
        this.bind();
        /** The id of the flight the view is about. */
        this.about = ports.store.flight?.id;
        this.unlisten = ports.store.listen((flight) => {
            if (flight && flight.id !== this.about) this.turnTo(flight);
            this.draw();
        });
        this.draw();
    }

    /**
     * Turns to another flight, which takes away what the view says about the one before and the ship chosen
     * there.
     *
     * @param {Flight} flight the flight that runs now
     */
    turnTo(flight) {
        this.about = flight.id;
        this.ship = this.ports.ship ?? null;
        this.notices.clear();
        this.editor.drop();
    }

    /** @returns {boolean} whether the member is ending the flight here */
    get ending() {
        return this.pace.sending === 'finish' || this.pace.sending === 'abandon';
    }

    /** Stops following the flight. */
    leave() {
        this.unlisten();
        this.editor.leave();
        this.maps?.leave();
        this.drawn = null;
        this.pace.leave();
    }

    /**
     * Finds a part of the view.
     *
     * @param {'said' | 'scroll' | 'head' | 'body' | 'notice' | 'foot'} name its name
     * @returns {HTMLElement} the part
     */
    part(name) {
        return /** @type {HTMLElement} */ (this.host.querySelector(`[data-flight-${name}]`));
    }

    /**
     * Hears the buttons, the checkboxes, the entered values and the choice of a ship. Each of them is about
     * the flight as it was drawn, which another device may have changed since.
     */
    bind() {
        this.host.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { flightAct = '', flightAbout, flightStore, routeEdit } = button?.dataset ?? {};
            const flight = this.drawn;
            if (!flight || button?.getAttribute('aria-disabled') === 'true') return;
            this.actions[flightAct]?.(flight, flightAbout);
            if (routeEdit) this.editor.act(flight, routeEdit, button?.dataset);
            if (flightStore) void this.writeBack?.act(flight, flightStore);
        });
        this.host.addEventListener('change', (event) => {
            const field = /** @type {HTMLInputElement | HTMLSelectElement} */ (event.target);
            const { flightTick } = field.dataset;
            if (flightTick && this.drawn && 'checked' in field) {
                void this.ticks.toggle(this.drawn, flightTick, field.checked);
            }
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
     * Says why a write did not count and draws the flight as it is: in a toast once its flight is over. What the
     * page told already stays unsaid. What became of a write whose answer got lost the store knows.
     *
     * @param {FlightOutcome} outcome how the write ended
     * @returns {boolean} whether it counts
     */
    settled(outcome) {
        const { ok, reason, isTold } = outcome;
        if (ok || reason === 'unknown') {
            this.notices.forget('flight');
            this.draw();
        } else if (!isTold) {
            if (reason === 'ended') showFrontendErrorToast(outcomeText(outcome));
            else this.say(outcomeText(outcome));
        }
        return ok;
    }

    /**
     * Says something about the flight, in a toast once the view is gone.
     *
     * @param {string} text what
     */
    say(text) {
        if (this.editor?.left) {
            showFrontendErrorToast(text);
            return;
        }
        this.notices.tell('flight', text);
        this.draw();
    }

    /**
     * Moves the convoy and shows the new step from its top, unless the timeline shows by then. While one
     * step is under way, no other starts.
     *
     * @param {Flight} flight the flight as the member saw it
     * @param {1 | -1} by on, or back from a leg
     */
    async move(flight, by) {
        const outcome = await this.pace.send(by > 0 ? 'on' : 'back', () =>
            this.ports.store.move(flight, by),
        );
        if (!outcome) return;
        if (outcome.ok && !this.adjusting) this.top = '#flight-step';
        this.settled(outcome);
    }

    /**
     * Shows the timeline or the step from its top.
     *
     * @param {boolean} adjusting whether the timeline shows
     */
    adjust(adjusting) {
        this.adjusting = adjusting;
        this.top = adjusting ? '#flight-adjust' : '#flight-step';
        this.draw();
    }

    /** Shows the body from its top. In a low window it scrolls together with the head, which leaves the view. */
    toTop() {
        const body = this.part('body');
        body.scrollTop = 0;
        body.scrollIntoView({ block: 'start' });
    }

    /** Scrolls to the top and moves the focus to the heading that waits for it. */
    showTop() {
        const { top } = this;
        if (top === null) return;
        this.top = null;
        this.toTop();
        /** @type {HTMLElement | null} */ (this.host.querySelector(top))?.focus();
    }

    /**
     * Scrolls up to the banner of an edit that was not applied, once for each edit.
     *
     * @param {FlightScene} scene the flight as it is drawn
     */
    showBanner({ editing: { refused } }) {
        if (refused === this.warned) return;
        this.warned = refused;
        if (refused) this.toTop();
    }

    /**
     * Gives the flight up once the member confirms it.
     *
     * @param {Flight} flight the flight as the member saw it
     */
    async abandon(flight) {
        const sure = await showKrtConfirm(
            routeText(flightKey(flight, 'flight.abandon.title')),
            routeText(flightKey(flight, 'flight.abandon.text')),
            routeText('flight.abandon'),
            routeText('flight.abandon.not'),
        );
        if (sure && this.drawn) await this.end(flight, 'abandon');
    }

    /**
     * Completes the flight, which the member confirms when loading jobs are left.
     *
     * @param {Flight} flight the flight as the member saw it
     */
    async finish(flight) {
        const { loadingJobs = [] } = flight;
        const open = loadingJobs.filter((job) => !isTicked(job)).length;
        const sure =
            open === 0 ||
            (await showKrtConfirm(
                routeText('flight.finish.title'),
                countText(flightKey(flight, 'flight.finish.text'), open),
                routeText('flight.finish'),
            ));
        if (sure && this.drawn) await this.end(flight, 'finish');
    }

    /**
     * Ends the flight and tells the surface.
     *
     * @param {Flight} flight the flight as the member saw it
     * @param {'finish' | 'abandon'} how at its last stop, or before
     */
    async end(flight, how) {
        const outcome = await this.pace.send(how, () => this.ports.store.end(flight, how));
        if (outcome && this.settled(outcome) && this.drawn) {
            this.ports.onEnded?.(flight, outcome.body?.historyEntryId ?? null);
        }
    }

    /**
     * Describes what is drawn.
     *
     * @param {Flight} sent the flight as the backend sent it
     * @returns {FlightScene} the flight with the ratings that count and what the view knows
     */
    scene(sent) {
        const { route = {}, request } = sent;
        const { rated } = this.ports.store;
        this.ratings.follow(route.stops ?? [], rated ?? { asked: 0 });
        const flight = { ...sent, route: this.ratings.complete(route, request?.offers ?? {}) };
        const { choices, fleet } = this.ports;
        const { ship, ratings } = this;
        const rights = this.ports.rights(flight);
        const adjusting = this.adjusting && rights.fly;
        const { ticks: desk, editor: editing } = this;
        const { writeBack } = this;
        const stored = writeBack && { ways: writeBack.ways(flight), running: writeBack.storing };
        return { flight, choices, rights, fleet, ship, ratings, desk, editing, adjusting, stored };
    }

    /**
     * Draws the flight and leaves the focus where it is, or on what took its place. Once the flight ended,
     * the last drawing stays until the surface closes the view.
     */
    drawNow() {
        const { flight } = this.ports.store;
        if (!flight || (this.drawn === null && this.editor.left)) return;
        this.drawn = flight;
        const scene = this.scene(flight);
        const buttons = this.foot(scene);
        this.pace.follow(flight, buttons);
        keepFocus(
            this.host,
            () => this.patch(scene, buttons),
            scene.adjusting ? '#flight-adjust' : '#flight-step',
        );
        this.showTop();
        this.showBanner(scene);
        if (scene.flight.route?.stops) this.maps?.show(scene.flight.route, flight.step);
        this.follow();
    }

    /**
     * Writes what differs from the last drawing.
     *
     * @param {FlightScene} scene the flight
     * @param {FootButton[]} buttons the buttons of the foot
     */
    patch(scene, buttons) {
        const said = this.part('said');
        const demand = scene.adjusting ? '' : flightDemand(scene);
        const saying = [this.saying(scene), demand].filter(Boolean).join(' ');
        if (said.textContent !== saying) said.textContent = saying;
        patchHtml(this.part('head'), flightHead(scene));
        patchHtml(this.part('body'), krtHtml`${this.edit(scene)}${this.content(scene, demand)}`);
        // A tapped checkbox no longer follows its attribute.
        for (const box of this.host.querySelectorAll('[data-flight-tick]')) {
            /** @type {HTMLInputElement} */ (box).checked = box.hasAttribute('checked');
        }
        const notice = this.part('notice');
        const notices = this.notices.render();
        patchHtml(notice, krtHtml`${notices}`);
        notice.hidden = notices.length === 0;
        const foot = this.part('foot');
        patchHtml(foot, krtHtml`${buttons.map((button) => this.footButton(button))}`);
        foot.hidden = buttons.length === 0;
        foot.setAttribute('aria-busy', String(this.pace.sending !== null));
    }

    /**
     * Renders a button of the foot. One that is only locked for a moment keeps the focus, and the one whose
     * write is under way says so.
     *
     * @param {FootButton} button the button
     * @returns {KrtHtml} the button
     */
    footButton({ act, look, text, barred = false }) {
        const { resting, sending } = this.pace;
        const locked = resting !== null || (sending !== null && act !== 'adjusted');
        return krtHtml`<button type="button" class="btn ${look}" data-flight-act="${act}"${
            barred ? krtHtml` disabled` : ''
        }${locked ? krtHtml` aria-disabled="true"` : ''}>${
            act === sending ? routeText('flight.job.saving') : text
        }</button>`;
    }

    /**
     * Says to a screen reader what changed beside the focus.
     *
     * @param {FlightScene} scene the flight
     * @returns {string} that an edit runs or waits for the route tool, that a step is being saved, what a
     *     new plan of the rest came from, or nothing
     */
    saying({ flight, editing }) {
        if (editing.pending) return routeText(editing.isOff ? 'status.off' : 'edit.running');
        if (this.pace.sending) return routeText('flight.job.saving');
        const replanned = this.news.about(flight);
        return replanned ? `${routeText('flight.card')}: ${replanned.what}` : '';
    }

    /**
     * Renders what the member works on.
     *
     * @param {FlightScene} scene the flight
     * @param {string} demand the open sales warning, empty when none is needed
     * @returns {KrtHtml} the timeline, or the step with what follows it
     */
    content(scene, demand) {
        const { flight, adjusting } = scene;
        const replanned = this.news.about(flight);
        const card = replanned && replannedCard(replanned, scene);
        if (adjusting) return adjustStep(scene, card);
        const hint =
            demand &&
            krtHtml`<div class="alert alert-warning flight-hint" id="flight-hint-demand" data-flight-hint="demand"><p>${demand}</p></div>`;
        const description = demand ? krtHtml` aria-describedby="flight-hint-demand"` : null;
        const step = placeOf(flight).onLeg
            ? legStep(scene, description)
            : stopStep(scene, description);
        return krtHtml`${hint}${step}${card}${flightHints(scene)}${nextStops(scene, this.all)}${this.onMap(flight)}`;
    }

    /**
     * Renders the small map and the way to the starmap.
     *
     * @param {Flight} flight the flight
     * @returns {KrtHtml | null} both, or null over the map
     */
    onMap(flight) {
        const { onMap } = this.ports;
        if (!onMap) return null;
        return krtHtml`<div class="flight-map">${mapsPlace()}<a class="btn btn-ghost" href="${onMap(flight, null)}">${routeText(
            'map.open',
        )}</a></div>`;
    }

    /**
     * Renders the state of an edit.
     *
     * @param {FlightScene} scene the flight
     * @returns {KrtHtml | null} that it runs, why it was not applied, or null without one
     */
    edit({ flight, rights: { fly: flies }, editing: { pending, refused, busy: locked, isOff } }) {
        if (pending) {
            const { tint, markup } = isOff ? switchedOffStatus() : workingStatus('edit.running');
            return krtHtml`<div class="alert alert-${tint} route-status" id="flight-editing">${markup}</div>`;
        }
        return refused && conflictBanner(refused, flight, { locked, flies });
    }

    /**
     * Lists the buttons that move the convoy, end the flight or leave the timeline.
     *
     * @param {FlightScene} scene the flight
     * @returns {FootButton[]} the buttons, none for a reader
     */
    foot({ flight, choices, rights, editing, adjusting }) {
        const { onLeg, stop, last } = placeOf(flight);
        if (adjusting) {
            return [{ act: 'adjusted', look: 'btn--cta', text: routeText('flight.adjust.back') }];
        }
        if (onLeg) {
            return rights.fly
                ? [
                      { act: 'back', look: 'btn-ghost', text: routeText('flight.back') },
                      { act: 'on', look: 'btn--cta', text: routeText('flight.arrived') },
                  ]
                : [];
        }
        /** @type {FootButton[]} */
        const abandon = rights.abandon
            ? [{ act: 'abandon', look: 'btn-quiet-danger', text: routeText('flight.abandon') }]
            : [];
        if (!rights.fly) return abandon;
        if (last) {
            const barred =
                editing.busy || appendBarrier(flight, choices.limits.routeStops) !== null;
            return [
                ...abandon,
                { act: 'append', look: 'btn-outline', text: routeText('flight.append'), barred },
                { act: 'finish', look: 'btn--cta', text: routeText('flight.finish') },
            ];
        }
        const open = openAt(flight, stop);
        const done = open > 0 ? routeText('flight.done.open', open) : routeText('flight.done');
        return [...abandon, { act: 'on', look: 'btn--cta', text: done }];
    }
}
