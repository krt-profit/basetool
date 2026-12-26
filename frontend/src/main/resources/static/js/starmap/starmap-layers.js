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
 * The layers of the map (REQ-MAP-031, ADR-0483): a layer registers, has a place in the order, can be
 * switched and supplies data only. The scene places that data, the views draw it. It knows nothing of
 * the page.
 */

/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/** @typedef {'planned' | 'current' | 'done' | 'unknown'} LayerState */

/**
 * How a way goes from one point to the next: straight, over the body both stand on, or through a jump
 * tunnel.
 *
 * @typedef {'line' | 'arc' | 'tunnel'} WayKind
 */

/**
 * A way over map objects.
 *
 * @typedef {object} LayerPath
 * @property {string[]} points the objects it passes in flying order, at least two; a point the map has
 *     no object for is left out
 * @property {WayKind[]} [ways] how it goes from each point to the next, straight unless it says else
 * @property {LayerState} state how it is drawn
 * @property {'route' | 'measure'} look the colour and stroke
 * @property {string} [label] a short text at its middle
 * @property {string} [direct] what it says instead where the view leaves the waypoints out
 * @property {string} [next] what the mark that leads to the next level names as its goal
 */

/**
 * A short text at an object, such as the number of a stop.
 *
 * @typedef {object} LayerBadge
 * @property {string} on the object
 * @property {string} text the text
 * @property {LayerState} state how it is drawn
 * @property {'route' | 'measure'} look the colour
 */

/**
 * A sign at an object or on a way.
 *
 * @typedef {object} LayerSign
 * @property {string | { from: string, to: string }} on the object, or the ends of the way in whose
 *     middle it stands
 * @property {'stock-own' | 'stock-unit' | 'ship' | 'warning'} sign the sign
 */

/**
 * What a layer supplies for the map.
 *
 * @typedef {object} LayerData
 * @property {LayerPath[]} [paths] the ways
 * @property {LayerBadge[]} [badges] the short texts
 * @property {LayerSign[]} [signs] the signs
 * @property {{ title: string, rows: { id: string, name: string, detail: string }[] }} [list] the same
 *     in words, shown above the places
 * @property {string[]} [single] the objects that show with a marker of their own, whatever would hide
 *     them
 * @property {string[]} [named] the only places that keep a name
 * @property {string[]} [front] the only places that stay in front; every other one steps back
 */

/**
 * A layer.
 *
 * @typedef {object} MapLayer
 * @property {string} id its id, also the name of its remembered switch
 * @property {string} name what its switch says
 * @property {number} order its place among the layers; a higher one lies above
 * @property {boolean} on whether it starts switched on
 * @property {boolean} [fixed] whether it always shows and has no switch
 * @property {(model: StarmapModel) => LayerData} supply supplies its data
 */

/**
 * The data of all layers that are switched on, from the lowest to the highest.
 *
 * @typedef {object} LayerView
 * @property {LayerPath[]} paths the ways
 * @property {LayerBadge[]} badges the short texts
 * @property {LayerSign[]} signs the signs
 * @property {NonNullable<LayerData['list']>[]} lists the lists
 * @property {Set<string>} single the objects that keep a marker of their own
 * @property {Set<string> | null} named the only places that keep a name, or null when all may
 * @property {Set<string> | null} front the only places in front, or null when none steps back
 */

/** Holds the layers and their switches. */
export class LayerRegistry {
    constructor() {
        /** @type {MapLayer[]} */
        this.layers = [];
        /** @type {Map<string, boolean>} */
        this.switches = new Map();
    }

    /**
     * Adds a layer.
     *
     * @param {MapLayer} layer the layer
     */
    register(layer) {
        if (this.layers.some(({ id }) => id === layer.id)) {
            throw new Error(`The map has a layer ${layer.id} already`);
        }
        this.layers = [...this.layers, layer].sort((a, b) => a.order - b.order);
    }

    /**
     * Whether a layer is switched on.
     *
     * @param {MapLayer} layer the layer
     * @returns {boolean} its switch, or its starting state while nobody switched it; true for a fixed one
     */
    isOn(layer) {
        return layer.fixed === true || (this.switches.get(layer.id) ?? layer.on);
    }

    /**
     * Switches a layer.
     *
     * @param {string} id the layer
     * @param {boolean} on whether it shows
     */
    switchTo(id, on) {
        this.switches.set(id, on);
    }

    /**
     * Collects what the switched layers supply.
     *
     * @param {StarmapModel} model the loaded objects
     * @returns {LayerView} their data
     */
    collect(model) {
        const data = this.layers
            .filter((layer) => this.isOn(layer))
            .map((layer) => layer.supply(model));
        const fronts = data.flatMap(({ front }) => (front ? [front] : []));
        const names = data.flatMap(({ named }) => (named ? [named] : []));
        return {
            paths: data.flatMap(({ paths = [] }) => paths),
            badges: data.flatMap(({ badges = [] }) => badges),
            signs: data.flatMap(({ signs = [] }) => signs),
            lists: data.flatMap(({ list }) => (list ? [list] : [])),
            single: new Set(data.flatMap(({ single = [] }) => single)),
            named: names.length > 0 ? new Set(names.flat()) : null,
            front: fronts.length > 0 ? new Set(fronts.flat()) : null,
        };
    }
}
