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
 * The starmap page (REQ-MAP-013, REQ-MAP-025, REQ-MAP-027, REQ-MAP-032): loads the systems one after
 * the other, hands taps, keys and buttons to the navigator and keeps map, breadcrumb, place list and
 * notes in step with the level on screen.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { readChoices, storeChoices } from '/js/starmap/starmap-choices.js';
import { renderCrumbs } from '/js/starmap/starmap-crumbs.js';
import { nodeAt } from '/js/starmap/starmap-crowding.js';
import { bindGestures } from '/js/starmap/starmap-gestures.js';
import { Glide } from '/js/starmap/starmap-glide.js';
import { keyAction } from '/js/starmap/starmap-keys.js';
import { LayerRegistry } from '/js/starmap/starmap-layers.js';
import { listHeading, renderPlaceList } from '/js/starmap/starmap-list.js';
import { StarmapLoader } from '/js/starmap/starmap-loader.js';
import { bindMenu, renderMenu } from '/js/starmap/starmap-menu.js';
import { StarmapModel } from '/js/starmap/starmap-model.js';
import { MapNavigator } from '/js/starmap/starmap-navigator.js';
import { renderNotes, RETRY_ALL } from '/js/starmap/starmap-notes.js';
import { bindSheet, lowerFullSheet, raiseSheet } from '/js/starmap/starmap-sheet.js';
import { MapStage } from '/js/starmap/starmap-stage.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { SchemaView } from '/js/starmap/starmap-view-schema.js';
import { TopView } from '/js/starmap/starmap-view-top.js';
import { describeNode } from '/js/starmap/starmap-voice.js';

/** @import { MapView } from '/js/starmap/starmap-frame.js' */
/** @import { KeyAction } from '/js/starmap/starmap-keys.js' */
/** @import { ListState } from '/js/starmap/starmap-list.js' */

/** The page's path, also the base of its reads. */
const PAGE_URL = '/starmap';

/** How long the list waits for a moving map to rest, in milliseconds. */
const LIST_DELAY = 90;

/** Matches a member who wants no movement. */
const REDUCED_MOTION = '(prefers-reduced-motion: reduce)';

/**
 * Finds an element the template always renders.
 *
 * @param {string} id the element's id
 * @returns {HTMLElement} the element
 */
function pageElement(id) {
    const el = document.getElementById(id);
    if (!el) throw new Error(`The starmap page has no #${id}`);
    return el;
}

/** Runs the page. */
function initStarmap() {
    const page = pageElement('starmap');
    const stage = pageElement('starmap-stage');
    const canvas = /** @type {SVGSVGElement} */ (
        /** @type {unknown} */ (pageElement('starmap-canvas'))
    );
    const menu = pageElement('starmap-menu');
    const controls = pageElement('starmap-controls');
    const upButton = pageElement('starmap-up');
    const crumbs = pageElement('starmap-crumbs');
    const panel = pageElement('starmap-places');
    const heading = pageElement('starmap-list-heading');
    const grip = pageElement('starmap-list-grip');
    const list = pageElement('starmap-list');
    const voice = pageElement('starmap-voice');
    const regions = {
        status: pageElement('starmap-status'),
        alerts: pageElement('starmap-alerts'),
    };

    const model = new StarmapModel();
    /** @type {Record<string, MapView>} */
    const views = { top: new TopView(), schema: new SchemaView() };
    const navigator = new MapNavigator(model, views.top);
    const layers = new LayerRegistry();
    const storage = () => window.localStorage;
    const choices = readChoices(storage);
    Object.entries(choices.layers).forEach(([id, on]) => layers.switchTo(id, on));
    /** @type {Set<string> | null} */
    let onScreen = null;
    let listTimer = 0;

    const loader = new StarmapLoader({
        readOverview: () => krtFetch.getJson(`${PAGE_URL}/overview`),
        readSystem: (id) => krtFetch.getJson(`${PAGE_URL}/systems/${encodeURIComponent(id)}`),
        onOverview: (overview) => model.setOverview(overview),
        onSystem: (system) => model.setSystem(system),
        onState: render,
    });
    const map = new MapStage(
        canvas,
        navigator.view,
        () => ({ model, ...navigator.place, layers: layers.collect(model) }),
        (shown) => {
            onScreen = shown;
            window.clearTimeout(listTimer);
            listTimer = window.setTimeout(() => renderPlaceList(list, listState()), LIST_DELAY);
        },
    );
    const glide = new Glide(navigator.view, () => map.draw(), {
        request: (step) => window.requestAnimationFrame(step),
        cancel: (handle) => window.cancelAnimationFrame(handle),
        still: () => window.matchMedia(REDUCED_MOTION).matches,
    });

    /**
     * Collects what the list shows: the places of an opened group, else what the map shows and what it
     * cannot draw.
     *
     * @returns {ListState} the state
     */
    function listState() {
        const { focus, selected, listed } = navigator.place;
        const system = systemOf(focus);
        return {
            model,
            focus,
            selected,
            loading: system === null ? loader.overview : (loader.systems.get(system) ?? 'waiting'),
            lists: layers.collect(model).lists,
            visible: ({ id, drawn }) =>
                listed ? listed.includes(id) : !drawn || onScreen === null || onScreen.has(id),
        };
    }

    /**
     * Finds the star system of a level.
     *
     * @param {string | null} level a star system, planet or moon, or null for the overview
     * @returns {string | null} the star system
     */
    function systemOf(level) {
        return level === null ? null : (model.objects.get(level)?.systemId ?? level);
    }

    /** Renders everything that follows the level, the selection and the loading states. */
    function render() {
        const state = listState();
        renderCrumbs(crumbs, model, state.focus);
        heading.textContent = listHeading(state);
        grip.textContent = heading.textContent;
        canvas.setAttribute('aria-label', mapText('canvas', heading.textContent));
        upButton.setAttribute('aria-disabled', String(state.focus === null));
        renderPlaceList(list, state);
        renderNotes(regions, loader, model);
        map.redraw();
    }

    /**
     * Names the view on screen.
     *
     * @returns {string} the chosen view, or *Aufsicht* when none on offer was chosen
     */
    function currentView() {
        return choices.view !== null && Object.hasOwn(views, choices.view) ? choices.view : 'top';
    }

    /** Hands the map to the chosen view, which keeps level, selection and layers. */
    function showView() {
        const view = views[currentView()];
        if (view === navigator.view) return;
        glide.finish();
        view.reset();
        for (const user of [navigator, map, glide]) user.view = view;
        const { focus, selected } = navigator.place;
        if (selected !== null) view.bringIntoView(selected, model, focus, map.size());
    }

    /** Shows and remembers what the member chose in the menu. */
    function applyChoices() {
        storeChoices(storage, choices);
        showView();
        map.showStars(choices.stars);
        renderMenu(menu, {
            views: Object.keys(views),
            view: currentView(),
            layers: layers.layers.map((layer) => ({
                id: layer.id,
                name: layer.name,
                on: layers.isOn(layer),
            })),
            stars: choices.stars,
        });
        render();
    }

    /**
     * Lets the navigator do something and follows it: a new level is loaded, shown at once and named,
     * within a level the view glides.
     *
     * @param {() => void} change what the navigator does
     */
    function act(change) {
        const { focus } = navigator.place;
        glide.run(() => {
            change();
            return navigator.place.focus === focus;
        });
        follow(focus);
    }

    /**
     * Follows a step of the navigator.
     *
     * @param {string | null} before the level before the step
     */
    function follow(before) {
        const { focus, listed } = navigator.place;
        if (focus !== before) {
            onScreen = null;
            loader.want(systemOf(focus));
            if (listState().loading === 'failed') lowerFullSheet(panel);
        }
        if (listed) raiseSheet(panel);
        render();
        if (focus !== before) voice.textContent = heading.textContent;
    }

    /**
     * Does what a key on the map does.
     *
     * @param {KeyAction} action what it does
     * @param {boolean} held whether the key is held
     */
    function press(action, held) {
        const screen = { size: map.size(), nodes: map.nodes(), held };
        if (action.does === 'zoom') {
            act(() => navigator.step(action.direction, screen));
            return;
        }
        if (action.does === 'move') {
            act(() => navigator.moveCursor(action.direction, screen));
            const node = map.nodes().find(({ id }) => id === navigator.place.cursor);
            if (node) voice.textContent = describeNode(node);
            return;
        }
        if (held) return;
        if (action.does === 'escape') {
            act(() => navigator.escape());
            return;
        }
        const node = screen.nodes.find(({ id }) => id === navigator.place.cursor);
        if (node) act(() => navigator.activate(node, screen.size));
    }

    canvas.addEventListener('keydown', (event) => {
        const action = keyAction(event);
        if (!action) return;
        event.preventDefault();
        press(action, event.repeat);
    });
    bindGestures(canvas, {
        onTap: ([x, y]) => {
            const node = nodeAt(map.nodes(), x, y);
            act(() => navigator.activate(node, map.size()));
        },
        onPan: (dx, dy) => {
            glide.finish();
            navigator.view.pan(dx, dy, map.size());
            map.redraw();
        },
        onZoom: (factor, about) => {
            const { focus } = navigator.place;
            glide.finish();
            navigator.zoomBy(factor, about, {
                size: map.size(),
                nodes: map.nodes(),
                now: performance.now(),
            });
            if (navigator.place.focus === focus) map.redraw();
            else follow(focus);
        },
    });
    controls.addEventListener('click', (event) => {
        const button = /** @type {Element} */ (event.target).closest('[data-map-control]');
        const control = button instanceof HTMLElement ? button.dataset.mapControl : undefined;
        if (control === 'up') act(() => navigator.up());
        else if (control === 'reset') act(() => navigator.view.reset());
        else if (control === 'in' || control === 'out')
            press({ does: 'zoom', direction: control }, false);
    });
    crumbs.addEventListener('click', (event) => {
        const step = /** @type {Element} */ (event.target).closest('[data-map-level]');
        if (step instanceof HTMLElement) act(() => navigator.go(step.dataset.mapLevel || null));
    });
    list.addEventListener('click', (event) => {
        const row = /** @type {Element} */ (event.target).closest('[data-map-id]');
        const id = row instanceof HTMLElement ? row.dataset.mapId : undefined;
        if (id) act(() => navigator.open(id, map.size()));
    });
    regions.alerts.addEventListener('click', (event) => {
        const action = /** @type {Element} */ (event.target).closest('[data-map-retry]');
        const what = action instanceof HTMLElement ? action.dataset.mapRetry : undefined;
        if (!what) return;
        if (what === RETRY_ALL) loader.start();
        else loader.retry(what);
        /** @type {HTMLElement | null} */ (crumbs.querySelector('[aria-current]'))?.focus();
    });
    bindMenu(menu, {
        onView: (id) => {
            choices.view = id;
            applyChoices();
        },
        onLayer: (id, on) => {
            choices.layers[id] = on;
            layers.switchTo(id, on);
            applyChoices();
        },
        onStars: (on) => {
            choices.stars = on;
            applyChoices();
        },
    });
    bindSheet(page, panel, stage);
    applyChoices();
    loader.start();
}

initStarmap();
