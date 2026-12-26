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
 * The map area of the page (REQ-MAP-026, REQ-MAP-027): it hands gestures, keys and buttons to the
 * navigator, draws the level in the chosen view and says where the keyboard stands. What lies around
 * the map hears of every step.
 */

import { nodeAt } from '/js/starmap/starmap-crowding.js';
import { bindGestures } from '/js/starmap/starmap-gestures.js';
import { Glide } from '/js/starmap/starmap-glide.js';
import { loadGlobe, offersGlobe } from '/js/starmap/starmap-globe-loader.js';
import { keyAction } from '/js/starmap/starmap-keys.js';
import { MapNavigator } from '/js/starmap/starmap-navigator.js';
import { freeRoom } from '/js/starmap/starmap-room.js';
import { MapStage } from '/js/starmap/starmap-stage.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { GlobeView } from '/js/starmap/starmap-view-globe.js';
import { SchemaView } from '/js/starmap/starmap-view-schema.js';
import { TopView } from '/js/starmap/starmap-view-top.js';
import { describeNode } from '/js/starmap/starmap-voice.js';

/** @import { MapNode, MapSize, MapView, ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { KeyAction } from '/js/starmap/starmap-keys.js' */
/** @import { LoadState } from '/js/starmap/starmap-loader.js' */
/** @import { LayerRegistry } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { MapPlace } from '/js/starmap/starmap-navigator.js' */

/**
 * The elements of the map area.
 *
 * @typedef {object} MapParts
 * @property {SVGSVGElement} canvas the drawing
 * @property {HTMLCanvasElement} backdrop the canvas of the 3D drawing behind it
 * @property {HTMLElement} controls the buttons on the map
 * @property {HTMLElement[]} buttons every element with buttons that lies over the map; the view
 *     fits its level beside them
 * @property {HTMLElement} chips the filter chips, beside which the level stands while room stays
 * @property {HTMLElement} up the button that goes one level up
 * @property {HTMLElement} voice the live region that says where the keyboard stands
 */

/**
 * Hears what happens on the map.
 *
 * @typedef {object} MapHandlers
 * @property {(before: MapPlace) => void} onStep hears a step of the member and where they were before
 * @property {() => void} onShown hears that other objects are on screen
 * @property {() => void} onGlobe hears of every change of the loading state of the 3D drawing
 */

/** Matches a member who wants no movement. */
const REDUCED_MOTION = '(prefers-reduced-motion: reduce)';

/** The view a member sees who chose none. */
const FIRST_VIEW = 'top';

/** The view that needs the 3D drawing. */
export const GLOBE_VIEW = 'globe';

/** Runs the map area. */
export class MapArea {
    /**
     * @param {MapParts} parts the elements
     * @param {StarmapModel} model the loaded objects
     * @param {LayerRegistry} layers the layers
     * @param {MapHandlers} handlers hears the steps
     */
    constructor(parts, model, layers, { onStep, onShown, onGlobe }) {
        this.parts = parts;
        this.onStep = onStep;
        this.onGlobe = onGlobe;
        /** @type {Record<string, MapView>} */
        this.views = {
            [FIRST_VIEW]: new TopView(),
            schema: new SchemaView(),
            ...(offersGlobe() ? { [GLOBE_VIEW]: new GlobeView() } : {}),
        };
        this.viewName = FIRST_VIEW;
        /** @type {LoadState} */
        this.globe = 'waiting';
        const first = this.views[FIRST_VIEW];
        this.model = model;
        this.navigator = new MapNavigator(model, first);
        this.stage = new MapStage(
            parts,
            first,
            () => ({ model, ...this.navigator.place, layers: layers.collect(model) }),
            { onDrawn: onShown, onResize: () => this.keepChosen() },
        );
        /**
         * The chosen object while it has to stay in view: from its choice until the member moves the
         * map.
         *
         * @type {string | null}
         */
        this.kept = null;
        this.glide = new Glide(first, (moving) => this.stage.step(moving), {
            request: (step) => window.requestAnimationFrame(step),
            cancel: (handle) => window.cancelAnimationFrame(handle),
            still: () => window.matchMedia(REDUCED_MOTION).matches,
        });
        this.bind();
    }

    /** @returns {MapPlace} where the member is */
    get place() {
        return this.navigator.place;
    }

    /** @returns {string[]} the views on offer */
    get viewNames() {
        return Object.keys(this.views);
    }

    /**
     * Shows a view, which keeps level, selection and layers.
     *
     * @param {string | null} wanted the view, or null when none was chosen
     * @returns {string} the view on screen, which stays while the wanted one is not on offer or not
     *     loaded
     */
    show(wanted) {
        const ready =
            wanted !== null &&
            Object.hasOwn(this.views, wanted) &&
            (wanted !== GLOBE_VIEW || this.globe === 'ready');
        const name = ready ? wanted : this.viewName;
        const view = this.views[name];
        if (view === this.navigator.view) return name;
        this.viewName = name;
        this.glide.finish();
        view.reset();
        for (const user of [this.navigator, this.stage, this.glide]) user.view = view;
        const { focus, selected } = this.place;
        if (selected !== null) view.bringIntoView(selected, this.model, focus, this.stage.size());
        return name;
    }

    /** Loads the 3D drawing unless it is there, under way or not on offer; also tries again. */
    async loadGlobe() {
        if (!Object.hasOwn(this.views, GLOBE_VIEW)) return;
        if (this.globe === 'ready' || this.globe === 'loading') return;
        this.globe = 'loading';
        this.onGlobe();
        try {
            const { GlobeDrawing } = await loadGlobe();
            this.stage.globe = new GlobeDrawing(this.parts.backdrop);
            this.globe = 'ready';
        } catch (_e) {
            this.globe = 'failed';
        }
        this.onGlobe();
    }

    /**
     * Follows the level: names the drawing, allows or refuses the way up, and draws.
     *
     * @param {string} name the level and the number of its places
     */
    render(name) {
        this.parts.canvas.setAttribute('aria-label', mapText('canvas', name));
        this.parts.up.setAttribute('aria-disabled', String(this.place.focus === null));
        this.stage.redraw();
    }

    /**
     * Says something to a screen reader.
     *
     * @param {string} text the text
     */
    say(text) {
        this.parts.voice.textContent = text;
    }

    /**
     * Goes to a level.
     *
     * @param {string | null} level a star system, planet or moon, or null for the overview
     */
    go(level) {
        this.act(() => this.navigator.go(level));
    }

    /**
     * Opens a system or body, or chooses a star or place.
     *
     * @param {string} id the system or object
     */
    open(id) {
        this.act(() => this.navigator.open(id, this.stage.size()));
    }

    /**
     * Follows a way to the level where it goes on. The focus stays on the map.
     *
     * @param {string} level the level its exit mark names
     */
    leave(level) {
        this.parts.canvas.focus({ preventScroll: true });
        this.go(level);
    }

    /**
     * Brings an object into view without choosing it.
     *
     * @param {string} id the object
     */
    look(id) {
        this.act(() => this.navigator.look(id, this.stage.size()));
    }

    /** Forgets the chosen object. */
    deselect() {
        this.act(() => this.navigator.deselect());
    }

    /**
     * Lets the navigator do something: within a level the view glides, another level appears at once.
     *
     * @param {() => void} change what the navigator does
     */
    act(change) {
        const before = this.place;
        this.glide.run(() => {
            change();
            return this.place.focus === before.focus;
        });
        const { selected } = this.place;
        if (selected !== before.selected) this.kept = selected;
        this.onStep(before);
    }

    /** Brings the chosen object back into view when the map area became too small for it. */
    keepChosen() {
        const { focus, selected } = this.place;
        if (selected === null || selected !== this.kept) return;
        this.glide.finish();
        const { view } = this.navigator;
        const size = this.stage.size();
        const node = view.frame(this.model, focus, size).nodes.find(({ id }) => id === selected);
        if (node && !liesWithin(node, size)) view.bringIntoView(selected, this.model, focus, size);
    }

    /**
     * Does what a key on the map does.
     *
     * @param {KeyAction} action what it does
     * @param {boolean} held whether the key is held
     */
    press(action, held) {
        const { navigator } = this;
        const screen = { size: this.stage.size(), nodes: this.stage.nodes(), held };
        const standing = () => this.stage.nodes().find(({ id }) => id === this.place.cursor);
        if (action.does === 'zoom' || action.does === 'move') this.kept = null;
        if (action.does === 'zoom') {
            this.act(() => navigator.step(action.direction, screen));
        } else if (action.does === 'move') {
            this.act(() => navigator.moveCursor(action.direction, screen));
            const node = standing();
            if (node) this.say(describeNode(node));
        } else if (held) {
            return;
        } else if (action.does === 'escape') {
            this.act(() => navigator.escape());
        } else {
            const node = standing();
            if (!node) return;
            this.act(() => navigator.activate(node, screen.size));
            if (node.type === 'group' && !this.place.listed) this.say(mapText('nearer'));
        }
    }

    /**
     * Zooms by wheel or pinch. A zoom that leaves the level or closes the list of a group is a step.
     *
     * @param {number} factor how much nearer, below 1 for farther
     * @param {ScreenPoint} about the point that stays where it is
     */
    zoomBy(factor, about) {
        const before = this.place;
        this.kept = null;
        this.glide.finish();
        this.navigator.zoomBy(factor, about, {
            size: this.stage.size(),
            nodes: this.stage.nodes(),
            now: performance.now(),
        });
        const { focus, listed } = this.place;
        this.stage.move();
        if (focus !== before.focus || listed !== before.listed) this.onStep(before);
    }

    /** Binds keys, gestures and buttons. */
    bind() {
        const { canvas, controls } = this.parts;
        canvas.addEventListener('keydown', (event) => {
            const exit = /** @type {Element} */ (event.target)
                .closest('[data-map-exit]')
                ?.getAttribute('data-map-exit');
            if (exit && (event.key === 'Enter' || event.key === ' ')) {
                event.preventDefault();
                this.leave(exit);
                return;
            }
            const action = keyAction(event);
            if (!action || (action.does === 'escape' && this.navigator.pick)) return;
            event.preventDefault();
            this.press(action, event.repeat);
        });
        bindGestures(canvas, {
            onTap: ([x, y]) => {
                const exit = this.stage.exitAt([x, y]);
                if (exit !== null) {
                    this.leave(exit);
                    return;
                }
                const node = nodeAt(this.stage.nodes(), x, y);
                this.act(() => this.navigator.activate(node, this.stage.size()));
            },
            onPan: (dx, dy) => {
                this.kept = null;
                this.glide.finish();
                this.navigator.view.pan(dx, dy, this.stage.size(), this.place.focus);
                this.stage.move();
            },
            onZoom: (factor, about) => this.zoomBy(factor, about),
        });
        controls.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('[data-map-control]');
            const control = button instanceof HTMLElement ? button.dataset.mapControl : undefined;
            if (control === 'up') this.act(() => this.navigator.up());
            else if (control === 'reset') this.act(() => this.navigator.view.reset());
            else if (control === 'in' || control === 'out') {
                this.press({ does: 'zoom', direction: control }, false);
            }
        });
    }
}

/**
 * Whether a node lies within the part of the map area that no button covers.
 *
 * @param {MapNode} node the node
 * @param {MapSize} size the map area
 * @returns {boolean} true when its middle does
 */
function liesWithin({ x, y }, size) {
    const free = freeRoom(size);
    return Math.abs(x - free.x) <= free.width / 2 && Math.abs(y - free.y) <= free.height / 2;
}
