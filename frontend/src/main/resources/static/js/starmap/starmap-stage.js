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
 * The map area of the starmap page: it measures itself, draws the current level in the current view
 * once per frame at most, and tells which objects are on screen.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { SurfacePainter } from '/js/starmap/starmap-painter.js';
import { composeScene, shownIn } from '/js/starmap/starmap-scene.js';
import { starfieldMarkup } from '/js/starmap/starmap-starfield.js';
import { sceneMarkup } from '/js/starmap/starmap-svg.js';
import { applyTones } from '/js/starmap/starmap-tones.js';

/** @import { MapNode, MapSize, MapView } from '/js/starmap/starmap-frame.js' */
/** @import { LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { MapScene } from '/js/starmap/starmap-scene.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * What the map area draws.
 *
 * @typedef {object} StageState
 * @property {StarmapModel} model the loaded objects
 * @property {string | null} focus the level on screen, or null for the overview
 * @property {string | null} selected the chosen object
 * @property {string | null} cursor the node the keyboard stands on
 * @property {LayerView} layers the data of the layers
 */

/** Matches a device that is used by finger. */
const COARSE_POINTER = '(pointer: coarse)';

/** Draws the map. */
export class MapStage {
    /**
     * @param {SVGSVGElement} canvas the map area, with `defs` for the surfaces and a group each for the
     *     star field and the scene
     * @param {MapView} view the view that places the level
     * @param {() => StageState} read what to draw
     * @param {(shown: Set<string>) => void} onDrawn hears which systems and objects are on screen
     *     after a drawing that changed them
     */
    constructor(canvas, view, read, onDrawn) {
        this.canvas = canvas;
        this.stars = /** @type {SVGGElement} */ (canvas.querySelector('.map-starfield'));
        this.drawing = /** @type {SVGGElement} */ (canvas.querySelector('[data-map-scene]'));
        this.painter = new SurfacePainter(
            /** @type {Element} */ (canvas.querySelector('[data-map-surfaces]')),
        );
        this.view = view;
        this.read = read;
        this.onDrawn = onDrawn;
        /** @type {MapScene | null} */
        this.scene = null;
        /** @type {Set<string>} */
        this.shown = new Set();
        this.queued = false;
        new ResizeObserver(() => {
            this.scatter();
            this.redraw();
        }).observe(canvas);
    }

    /**
     * Measures the map area.
     *
     * @returns {MapSize} its size and pointer
     */
    size() {
        return {
            width: this.canvas.clientWidth,
            height: this.canvas.clientHeight,
            touch: window.matchMedia(COARSE_POINTER).matches,
        };
    }

    /** Draws the star field for the size of the map area; it stays while the map moves. */
    scatter() {
        krtHtml.set(this.stars, starfieldMarkup(this.canvas.clientWidth, this.canvas.clientHeight));
    }

    /**
     * Shows or hides the star field.
     *
     * @param {boolean} on whether it shows
     */
    showStars(on) {
        this.stars.toggleAttribute('hidden', !on);
    }

    /** Asks for a drawing with the next frame; several requests share one. */
    redraw() {
        if (this.queued) return;
        this.queued = true;
        window.requestAnimationFrame(() => {
            this.queued = false;
            this.draw();
        });
    }

    /**
     * Lists the nodes on screen, after a drawing that still waits.
     *
     * @returns {MapNode[]} the nodes
     */
    nodes() {
        if (this.queued) this.draw();
        return this.scene?.nodes ?? [];
    }

    /** Draws the current level. A map area without room keeps what it showed. */
    draw() {
        const size = this.size();
        if (size.width === 0 || size.height === 0) return;
        const { model, focus, selected, cursor, layers } = this.read();
        this.scene = composeScene(
            this.view.frame(model, focus, size),
            size,
            { selected, cursor },
            { layers, model },
        );
        krtHtml.set(this.drawing, sceneMarkup(this.scene));
        applyTones(this.drawing);
        this.painter.provide(this.scene.nodes);
        const shown = shownIn(this.scene);
        if (shown.size === this.shown.size && [...shown].every((id) => this.shown.has(id))) return;
        this.shown = shown;
        this.onDrawn(shown);
    }
}
