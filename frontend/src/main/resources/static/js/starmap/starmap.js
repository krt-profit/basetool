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
 * The starmap page (REQ-MAP-013, REQ-MAP-025, REQ-MAP-032): loads the systems one after the other
 * and keeps map, breadcrumb, place list and notes in step with the level on screen.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { listHeading, renderPlaceList } from '/js/starmap/starmap-list.js';
import { StarmapLoader } from '/js/starmap/starmap-loader.js';
import { isEnterable, StarmapModel } from '/js/starmap/starmap-model.js';
import { renderNotes, RETRY_ALL } from '/js/starmap/starmap-notes.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { bindSheet, lowerFullSheet } from '/js/starmap/starmap-sheet.js';
import { MapStage } from '/js/starmap/starmap-stage.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { TopView } from '/js/starmap/starmap-view-top.js';

/** @import { ListState } from '/js/starmap/starmap-list.js' */

/** The page's path, also the base of its reads. */
const PAGE_URL = '/starmap';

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
    const crumbs = pageElement('starmap-crumbs');
    const panel = pageElement('starmap-places');
    const heading = pageElement('starmap-list-heading');
    const grip = pageElement('starmap-list-grip');
    const list = pageElement('starmap-list');
    const regions = {
        status: pageElement('starmap-status'),
        alerts: pageElement('starmap-alerts'),
    };

    const model = new StarmapModel();
    /** @type {string | null} */
    let focus = null;
    /** @type {string | null} */
    let selected = null;
    /** @type {Set<string> | null} */
    let onScreen = null;
    const view = new TopView();
    const map = new MapStage(
        canvas,
        view,
        () => ({ model, focus, selected, cursor: null }),
        (shown) => {
            onScreen = shown;
            renderPlaceList(list, listState());
        },
    );

    const loader = new StarmapLoader({
        readOverview: () => krtFetch.getJson(`${PAGE_URL}/overview`),
        readSystem: (id) => krtFetch.getJson(`${PAGE_URL}/systems/${encodeURIComponent(id)}`),
        onOverview: (overview) => model.setOverview(overview),
        onSystem: (system) => model.setSystem(system),
        onState: render,
    });

    /**
     * Collects what the list shows.
     *
     * @returns {ListState} the state
     */
    function listState() {
        const system = focus === null ? null : (model.objects.get(focus)?.systemId ?? focus);
        const loading =
            system === null ? loader.overview : (loader.systems.get(system) ?? 'waiting');
        return {
            model,
            focus,
            selected,
            loading,
            visible: (object) => !object.drawn || onScreen === null || onScreen.has(object.id),
        };
    }

    /** Renders the breadcrumb. */
    function renderCrumbs() {
        const steps = [{ id: '', name: mapText('overview') }, ...model.pathTo(focus)];
        const entries = steps.map(
            (step, index) =>
                krtHtml`<li><button type="button" class="map-crumbs__step" data-map-level="${
                    step.id
                }"${index === steps.length - 1 ? krtHtml` aria-current="true"` : ''}>${
                    step.name
                }</button></li>`,
        );
        updateRegion(crumbs, krtHtml`${entries}`);
    }

    /** Renders everything that follows the level, the selection and the loading states. */
    function render() {
        const state = listState();
        renderCrumbs();
        heading.textContent = listHeading(state);
        grip.textContent = heading.textContent;
        canvas.setAttribute('aria-label', mapText('canvas', heading.textContent));
        renderPlaceList(list, state);
        renderNotes(regions, loader, model);
        map.redraw();
    }

    /**
     * Goes to a level.
     *
     * @param {string | null} level a star system, planet or moon, or null for the overview
     * @param {string | null} [choice] the object chosen there
     */
    function go(level, choice = null) {
        if (level !== focus) {
            view.reset();
            onScreen = null;
        }
        focus = level;
        selected = choice;
        loader.want(level === null ? null : (model.objects.get(level)?.systemId ?? level));
        if (listState().loading === 'failed') lowerFullSheet(panel);
        render();
    }

    /**
     * Opens a system or body, or chooses a star or place.
     *
     * @param {string} id the system or object
     */
    function open(id) {
        const object = model.objects.get(id);
        if (!object) go(id);
        else if (isEnterable(object)) go(id);
        else {
            go(model.homeOf(object), id);
            view.bringIntoView(id, model, focus, map.size());
        }
    }

    crumbs.addEventListener('click', (event) => {
        const step = /** @type {Element} */ (event.target).closest('[data-map-level]');
        if (step instanceof HTMLElement) go(step.dataset.mapLevel || null);
    });
    list.addEventListener('click', (event) => {
        const row = /** @type {Element} */ (event.target).closest('[data-map-id]');
        if (row instanceof HTMLElement && row.dataset.mapId) open(row.dataset.mapId);
    });
    regions.alerts.addEventListener('click', (event) => {
        const action = /** @type {Element} */ (event.target).closest('[data-map-retry]');
        const what = action instanceof HTMLElement ? action.dataset.mapRetry : undefined;
        if (!what) return;
        if (what === RETRY_ALL) loader.start();
        else loader.retry(what);
        /** @type {HTMLElement | null} */ (crumbs.querySelector('[aria-current]'))?.focus();
    });
    bindSheet(page, panel, stage);
    loader.start();
}

initStarmap();
