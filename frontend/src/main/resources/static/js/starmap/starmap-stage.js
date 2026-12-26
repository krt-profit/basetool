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
import { NameMemory } from '/js/starmap/starmap-name-memory.js';
import { SurfacePainter } from '/js/starmap/starmap-painter.js';
import { composeScene, shownIn } from '/js/starmap/starmap-scene.js';
import { starfieldMarkup } from '/js/starmap/starmap-starfield.js';
import { sceneMarkup } from '/js/starmap/starmap-svg.js';
import { applyTones } from '/js/starmap/starmap-tones.js';
import { exitAt } from '/js/starmap/starmap-ways.js';

/** @import { MapNode, MapSize, MapView, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { GlobeDrawing } from '/js/starmap/starmap-globe.js' */
/** @import { LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */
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

/**
 * What of the level is on screen, or all of it in a view whose list names the whole level.
 *
 * @typedef {object} ShownObjects
 * @property {Set<string>} seen the systems and objects on screen
 * @property {Set<string>} behind the objects the level's own body hides
 */

/** Matches a device that is used by finger. */
const COARSE_POINTER = '(pointer: coarse)';

/**
 * Hears what the map area does.
 *
 * @typedef {object} StageHandlers
 * @property {() => void} onDrawn hears that other objects are on screen
 * @property {() => void} onResize hears that the map area has another size, before it is drawn
 */

/**
 * The elements of the map area.
 *
 * @typedef {object} StageParts
 * @property {SVGSVGElement} canvas the map area, with `defs` for the surfaces and a group each for the
 *     star field and the scene
 * @property {HTMLCanvasElement} backdrop what the 3D drawing draws on, behind the map area
 * @property {HTMLElement[]} buttons the buttons over the map area
 * @property {HTMLElement} chips the filter chips over the map area
 */

/** Draws the map. */
export class MapStage {
    /**
     * @param {StageParts} parts the elements
     * @param {MapView} view the view that places the level
     * @param {() => StageState} read what to draw
     * @param {StageHandlers} handlers hears drawings and sizes
     */
    constructor({ canvas, backdrop, buttons, chips }, view, read, { onDrawn, onResize }) {
        this.canvas = canvas;
        this.buttons = buttons;
        this.chips = chips;
        this.backdrop = backdrop;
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
        /** @type {ShownObjects | null} */
        this.shown = null;
        /**
         * The 3D drawing, once it is loaded.
         *
         * @type {GlobeDrawing | null}
         */
        this.globe = null;
        this.starry = true;
        this.queued = false;
        this.names = new NameMemory(() => this.redraw());
        new ResizeObserver(() => {
            this.scatter();
            if (hasRoom(this.size())) onResize();
            this.redraw();
        }).observe(canvas);
        backdrop.addEventListener('webglcontextrestored', () => this.redraw());
    }

    /**
     * Measures the map area.
     *
     * @returns {MapSize} its size, its pointer and what buttons and chips cover
     */
    size() {
        const area = this.canvas.getBoundingClientRect();
        /** @type {(part: HTMLElement) => ScreenBox} */
        const boxOf = (part) => {
            const { left, top, right, bottom } = part.getBoundingClientRect();
            return [left - area.left, top - area.top, right - area.left, bottom - area.top];
        };
        return {
            width: this.canvas.clientWidth,
            height: this.canvas.clientHeight,
            touch: window.matchMedia(COARSE_POINTER).matches,
            covered: this.buttons.map(boxOf),
            chips: [boxOf(this.chips)],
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
        this.starry = on;
        this.redraw();
    }

    /** Asks for a drawing with the next frame; several requests share one. */
    redraw() {
        if (this.queued) return;
        this.queued = true;
        window.requestAnimationFrame(() => {
            if (this.queued) this.draw();
        });
    }

    /** Asks for a drawing of a step of a movement by hand. */
    move() {
        this.names.moved();
        this.redraw();
    }

    /**
     * Draws a step of a movement.
     *
     * @param {boolean} moving false when the view has reached its place in one step
     */
    step(moving) {
        if (moving) this.names.moved();
        else this.names.settled();
        this.draw();
    }

    /** Forgets what is on screen, because another level or other objects are to be drawn. */
    forget() {
        this.shown = null;
    }

    /**
     * Tells what of the level is on screen, after a drawing that still waits.
     *
     * @returns {ShownObjects | null} the objects, or null while the level could not be drawn
     */
    onScreen() {
        if (this.queued) this.draw();
        return this.shown;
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

    /**
     * Finds the exit mark at a point, after a drawing that still waits.
     *
     * @param {ScreenPoint} at the point
     * @returns {string | null} the level it leads to, or null for none
     */
    exitAt([x, y]) {
        if (this.queued) this.draw();
        return exitAt(this.scene?.overlay.exits ?? [], x, y)?.to ?? null;
    }

    /**
     * Writes the scene. An exit mark that holds the focus keeps it, or hands it to the map area.
     *
     * @param {MapScene} scene the scene
     */
    write(scene) {
        const active = document.activeElement;
        const held =
            active !== null && this.drawing.contains(active)
                ? active.getAttribute('data-map-exit')
                : null;
        krtHtml.set(this.drawing, sceneMarkup(scene));
        if (held === null) return;
        const marks = /** @type {NodeListOf<SVGElement>} */ (
            this.drawing.querySelectorAll('[data-map-exit]')
        );
        const same = [...marks].find((mark) => mark.dataset.mapExit === held);
        (same ?? this.canvas).focus({ preventScroll: true });
    }

    /** Draws the current level. A map area without room keeps what it showed. */
    draw() {
        this.queued = false;
        const size = this.size();
        if (!hasRoom(size)) return;
        const { model, focus, selected, cursor, layers } = this.read();
        const frame = this.view.frame(model, focus, size);
        this.scene = composeScene(
            frame,
            size,
            { selected, cursor },
            { layers, model },
            this.names.before(this.view, focus),
        );
        this.names.keep(this.scene.kept);
        this.write(this.scene);
        applyTones(this.drawing);
        this.painter.provide(this.scene.nodes);
        this.drawBackdrop(size);
        const seen = this.view.whole
            ? new Set(frame.nodes.map(({ id }) => id))
            : shownIn(this.scene);
        const shown = { seen, behind: this.scene.behind };
        const before = this.shown;
        this.shown = shown;
        const same =
            before !== null &&
            sameIds(shown.seen, before.seen) &&
            sameIds(shown.behind, before.behind);
        if (!same) this.onDrawn();
    }

    /**
     * Draws what lies behind the nodes: the 3D drawing in the view *3D*, else the star field alone.
     *
     * @param {MapSize} size the map area
     */
    drawBackdrop(size) {
        const scene = this.globe === null ? null : (this.scene?.globe ?? null);
        this.backdrop.hidden = scene === null;
        this.stars.toggleAttribute('hidden', !this.starry || scene !== null);
        if (scene) this.globe?.draw(scene, size, this.starry);
    }
}

/**
 * Whether the map area has room for a drawing; a panel over it takes it away.
 *
 * @param {MapSize} size its size
 * @returns {boolean} true when both sides have a length
 */
function hasRoom({ width, height }) {
    return width > 0 && height > 0;
}

/**
 * Whether two sets hold the same ids.
 *
 * @param {Set<string>} a a set
 * @param {Set<string>} b another one
 * @returns {boolean} true for the same ids
 */
function sameIds(a, b) {
    return a.size === b.size && [...a].every((id) => b.has(id));
}
