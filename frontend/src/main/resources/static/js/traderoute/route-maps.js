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
 * The small maps beside a route (REQ-TRADE-195): one field per star system in flight order, which opens
 * the starmap there. Nothing is read before the fields are on screen.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { smallMap } from '/js/kernel/krt-small-map.js';
import { routeLayer } from '/js/traderoute/map-route-layer.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { SmallMap } from '/js/kernel/krt-small-map.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */

/**
 * What a field does.
 *
 * @typedef {object} RouteMapPorts
 * @property {(system: string | null) => string} href names the address of the starmap at a star system,
 *     or where the route opens by itself
 * @property {(system: string | null) => void} [open] opens the starmap there, left out where the address
 *     says it all
 */

/** @returns {KrtHtml} the place of the small maps in a route card */
export function mapsPlace() {
    return krtHtml`<div class="route-maps" data-route-maps role="group" aria-label="${routeText('map.small')}"></div>`;
}

/**
 * Names what has to be read to draw a route: the star systems of its stops, and the objects its ways
 * between star systems pass.
 *
 * @param {Route} route the route
 * @returns {{ names: Set<string>, objects: string[] }} the names and objects
 */
function wantedOf({ stops = [], legs = [] }) {
    const nameAt = (/** @type {number} */ index) => stops[index]?.starSystemName ?? '';
    return {
        names: new Set(stops.map((_stop, index) => nameAt(index))),
        objects: legs
            .filter((_leg, index) => nameAt(index) !== nameAt(index + 1))
            .flatMap(({ points = [] }) =>
                points.flatMap(({ starmapObjectId: id }) => (id ? [id] : [])),
            ),
    };
}

/**
 * Lists the star systems a route flies through.
 *
 * @param {Route} route the route
 * @param {StarmapModel} model the loaded objects
 * @returns {{ id: string, name: string, stops: number[] }[]} each of them once in flight order, with
 *     the numbers of its stops
 */
export function systemsOf({ stops = [], legs = [] }, { systems, objects }) {
    const byName = new Map([...systems.values()].map(({ id, name }) => [name, id]));
    const flown = stops.map(({ starSystemName }) => byName.get(starSystemName ?? ''));
    const passed = stops.flatMap((_stop, index) => [
        flown[index],
        ...(legs[index]?.points ?? []).map(
            ({ starmapObjectId: id }) => objects.get(id ?? '')?.systemId,
        ),
    ]);
    return [...new Set(passed)].flatMap((id) => {
        const system = systems.get(id ?? '');
        if (!system) return [];
        const numbers = flown.flatMap((at, index) => (at === system.id ? [index + 1] : []));
        return [{ id: system.id, name: system.name, stops: numbers }];
    });
}

/**
 * Renders the field of a star system.
 *
 * @param {ReturnType<typeof systemsOf>[number]} system the star system
 * @param {string} href where it leads
 * @returns {KrtHtml} the field with an empty drawing
 */
function field({ id, name, stops }, href) {
    const label =
        stops.length > 0
            ? countText('map.small.stops', stops.length, name, stops.join(', '))
            : routeText('map.small.through', name);
    return krtHtml`<a class="route-map" href="${href}" data-route-map="${id}" aria-label="${label}"><svg class="route-map__drawing" preserveAspectRatio="xMidYMid meet" aria-hidden="true"></svg><span class="route-map__name">${name}</span></a>`;
}

/** The small maps of the route an element shows. */
export class RouteMaps {
    /**
     * @param {HTMLElement} root the element the route card is drawn in
     * @param {RouteMapPorts} ports what a field does
     */
    constructor(root, { href, open }) {
        this.root = root;
        this.href = href;
        /** @type {{ box: HTMLElement, route: Route, step: number | null } | null} */
        this.shown = null;
        /** @type {IntersectionObserver | null} */
        this.sight = null;
        if (!open) return;
        root.addEventListener('click', (event) => {
            const pressed = /** @type {HTMLElement | null} */ (
                /** @type {Element} */ (event.target).closest('[data-route-map]')
            );
            const { ctrlKey, metaKey, shiftKey } = event;
            if (!pressed || ctrlKey || metaKey || shiftKey) return;
            event.preventDefault();
            open(pressed.dataset.routeMap || null);
        });
    }

    /**
     * Shows a route once its place is on screen. An earlier drawing stays until then.
     *
     * @param {Route} route the route
     * @param {number | null} [step] the step of the flight, left out for a route nobody flies
     */
    show(route, step = null) {
        const box = /** @type {HTMLElement | null} */ (
            this.root.querySelector('[data-route-maps]')
        );
        if (this.shown?.box === box && this.shown?.route === route) return;
        this.sight?.disconnect();
        this.shown = box && { box, route, step };
        if (!box) return;
        if (box.children.length === 0) {
            patchHtml(
                box,
                krtHtml`<div class="route-map" aria-busy="true"><p class="route-map__note" role="status"><span class="krt-spinner" aria-hidden="true"></span>${routeText(
                    'map.small.loading',
                )}</p></div>`,
            );
        }
        this.watch(box);
    }

    /**
     * Waits until the place is on screen.
     *
     * @param {HTMLElement} box the place
     */
    watch(box) {
        this.sight ??= new IntersectionObserver((entries) => {
            if (entries.some(({ isIntersecting }) => isIntersecting)) void this.draw();
        });
        this.sight.observe(box);
    }

    /** Stops waiting for the place, and lets a read that is under way draw nothing. */
    leave() {
        this.sight?.disconnect();
        this.shown = null;
    }

    /** Reads and draws the shown route. */
    async draw() {
        const { shown } = this;
        this.sight?.disconnect();
        if (!shown) return;
        const { box, route, step } = shown;
        /** @type {SmallMap | null} */
        let map;
        /** @type {StarmapModel} */
        let model;
        try {
            map = await smallMap();
            if (this.shown !== shown) return;
            if (!map) {
                this.lose(box);
                return;
            }
            model = await map.read(wantedOf(route));
        } catch (_ignored) {
            if (this.shown === shown) this.lose(box);
            return;
        }
        if (this.shown !== shown) return;
        const systems = systemsOf(route, model);
        if (systems.length === 0) {
            this.lose(box);
            return;
        }
        patchHtml(box, krtHtml`${systems.map((system) => field(system, this.href(system.id)))}`);
        const data = routeLayer(route, model, false, step);
        const fields = /** @type {NodeListOf<HTMLElement>} */ (
            box.querySelectorAll('[data-route-map]')
        );
        const drawn = Array.from(fields).map((link) =>
            map.draw(/** @type {SVGSVGElement} */ (link.querySelector('.route-map__drawing')), {
                model,
                system: link.dataset.routeMap ?? '',
                data,
                name: link.querySelector('.route-map__name'),
            }),
        );
        if (drawn.includes(false)) this.watch(box);
    }

    /**
     * Says that there is no drawing; the field still leads to the starmap. The next drawing of the
     * route card tries again.
     *
     * @param {HTMLElement} box the place
     */
    lose(box) {
        this.shown = null;
        patchHtml(
            box,
            krtHtml`<a class="route-map" href="${this.href(null)}" data-route-map=""><span class="route-map__note">${routeText(
                'map.small.lost',
            )}</span></a>`,
        );
    }
}
