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
 * The starmap page (REQ-MAP-013, REQ-MAP-025, REQ-MAP-031, REQ-MAP-032): loads the systems one after
 * the other and keeps breadcrumb, place list, details, notes and menu in step with the map.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { GLOBE_VIEW, MapArea } from '/js/starmap/starmap-area.js';
import { readChoices, storeChoices } from '/js/starmap/starmap-choices.js';
import { renderCrumbs } from '/js/starmap/starmap-crumbs.js';
import { PlaceDetails } from '/js/starmap/starmap-details.js';
import { MapFilter } from '/js/starmap/starmap-filter.js';
import { takeFilterStep } from '/js/starmap/starmap-filter-actions.js';
import { renderFilter } from '/js/starmap/starmap-filter-panel.js';
import { GoodOffers, RETRY_GOOD } from '/js/starmap/starmap-good.js';
import { GoodPicker } from '/js/starmap/starmap-good-picker.js';
import { LayerRegistry } from '/js/starmap/starmap-layers.js';
import { levelHeading, listHeading, renderPlaceList } from '/js/starmap/starmap-list.js';
import { StarmapLoader } from '/js/starmap/starmap-loader.js';
import { bindMenu, renderMenu } from '/js/starmap/starmap-menu.js';
import { isPlace, StarmapModel } from '/js/starmap/starmap-model.js';
import { renderNotes, RETRY_ALL, RETRY_GLOBE } from '/js/starmap/starmap-notes.js';
import { overviewTab } from '/js/starmap/starmap-overview-tab.js';
import { SidePanels } from '/js/starmap/starmap-panels.js';
import { bindPopover } from '/js/starmap/starmap-popover.js';
import { findPlaces } from '/js/starmap/starmap-search.js';
import { lowerFullSheet, raiseSheet } from '/js/starmap/starmap-sheet.js';
import { ShopsTab } from '/js/starmap/starmap-shops-tab.js';
import { stockSigns } from '/js/starmap/starmap-signs.js';
import {
    blockOf,
    blocksOn,
    registerStockLayers,
    stockNotes,
} from '/js/starmap/starmap-stock-layers.js';
import { StockPlaces } from '/js/starmap/starmap-stock-places.js';
import { StockTab } from '/js/starmap/starmap-stock-tab.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { tradeTab } from '/js/starmap/starmap-trade-tab.js';
import { describeStep } from '/js/starmap/starmap-voice.js';

/** @import { ListState } from '/js/starmap/starmap-list.js' */
/** @import { Pending, SearchState } from '/js/starmap/starmap-search-list.js' */
/** @import { MapPlace } from '/js/starmap/starmap-navigator.js' */

/** The page's path, also the base of its reads. */
const PAGE_URL = '/starmap';

/** How long the list waits for a moving map to rest, in milliseconds. */
const LIST_DELAY = 90;

/** How long the number of hits waits for the next letter before it is said, in milliseconds. */
const SAY_DELAY = 500;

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
    const crumbs = pageElement('starmap-crumbs');
    const menu = pageElement('starmap-menu');
    const filterParts = {
        menu: pageElement('starmap-filter'),
        chips: pageElement('starmap-chips'),
    };
    const panel = pageElement('starmap-places');
    const detailsPanel = pageElement('starmap-details');
    const heading = pageElement('starmap-list-heading');
    const grip = pageElement('starmap-list-grip');
    const list = pageElement('starmap-list');
    const searchField = /** @type {HTMLInputElement} */ (pageElement('starmap-search'));
    const regions = {
        status: pageElement('starmap-status'),
        alerts: pageElement('starmap-alerts'),
    };

    const filterButton = /** @type {HTMLElement} */ (
        filterParts.menu.querySelector('[aria-controls]')
    );

    const storage = () => window.localStorage;
    const choices = readChoices(storage);
    const layers = new LayerRegistry();
    Object.entries(choices.layers).forEach(([id, on]) => layers.switchTo(id, on));

    const model = new StarmapModel();
    const filter = new MapFilter(choices.filter);
    model.filter = filter;
    const stock = new StockPlaces(
        (block) => krtFetch.getJson(`${PAGE_URL}/matches/stock?block=${block}`),
        render,
    );
    registerStockLayers(layers, stock);
    const goods = new GoodOffers(({ type, id, side }) => {
        const query = type === 'commodity' ? { id, side } : { id };
        return krtFetch.getJson(`${PAGE_URL}/matches/${type}?${new URLSearchParams(query)}`);
    }, followGood);
    /** The good whose places were said last. */
    let told = goods.wanted;
    const goodPicker = new GoodPicker(
        /** @type {HTMLSelectElement} */ (pageElement('starmap-good')),
        pageElement('starmap-sides'),
        (good) => {
            filter.setGood(good);
            applyFilter();
        },
    );

    let listTimer = 0;
    let sayTimer = 0;
    /** What is searched, and the area that was on screen when it was typed. */
    let search = { term: '', area: /** @type {string | null} */ (null) };

    const loader = new StarmapLoader({
        readOverview: () => krtFetch.getJson(`${PAGE_URL}/overview`),
        readSystem: (id) => krtFetch.getJson(`${PAGE_URL}/systems/${encodeURIComponent(id)}`),
        onOverview: (overview) => model.setOverview(overview),
        onSystem: (system) => {
            model.setSystem(system);
            map.stage.forget();
        },
        onState: render,
    });
    const map = new MapArea(
        {
            canvas: /** @type {SVGSVGElement} */ (
                /** @type {unknown} */ (pageElement('starmap-canvas'))
            ),
            backdrop: /** @type {HTMLCanvasElement} */ (pageElement('starmap-globe')),
            controls: pageElement('starmap-controls'),
            up: pageElement('starmap-up'),
            voice: pageElement('starmap-voice'),
        },
        model,
        layers,
        {
            onStep: follow,
            onShown: () => {
                window.clearTimeout(listTimer);
                listTimer = window.setTimeout(() => renderPlaceList(list, listState()), LIST_DELAY);
            },
            onGlobe: applyChoices,
        },
    );

    const details = new PlaceDetails(
        {
            panel: detailsPanel,
            head: pageElement('starmap-details-head'),
            tabs: pageElement('starmap-details-tabs'),
            body: pageElement('starmap-details-body'),
        },
        model,
        [overviewTab, tradeTab, new ShopsTab((text) => map.say(text)), new StockTab()],
        () => map.deselect(),
    );
    window.addEventListener('focus', refresh);
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden) refresh();
    });
    const panels = new SidePanels({
        page: pageElement('starmap'),
        stage: pageElement('starmap-stage'),
        canvas: pageElement('starmap-canvas'),
        list: panel,
        details: detailsPanel,
    });

    /** Reads stock and prices on screen again, which have no other way to stay current. */
    function refresh() {
        details.refresh();
        readStock();
        goods.again();
    }

    /** Reads where the stock of the layers that are on lies. */
    function readStock() {
        blocksOn(layers).forEach((block) => stock.of(block).load());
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

    /**
     * Searches the loaded systems. The order stays while the member goes from hit to hit.
     *
     * @returns {SearchState | null} what was found, or null without a search
     */
    function searchState() {
        const { term, area } = search;
        if (term === '') return null;
        const found = findPlaces(model, term, area);
        const hits = found.filter(({ object }) => !isPlace(object) || filter.matches(object));
        return {
            hits,
            outside: found.length - hits.length,
            area: model.pathTo(area).at(-1)?.name ?? null,
            ...pending(),
        };
    }

    /**
     * Names the systems a list of all systems cannot cover yet.
     *
     * @returns {Pending} the systems
     */
    function pending() {
        const nameOf = (/** @type {string} */ id) => model.systems.get(id)?.name ?? '';
        return {
            loading: [...loader.in('waiting'), ...loader.in('loading')].map(nameOf),
            failed: loader.in('failed').map(nameOf),
        };
    }

    /**
     * Collects what the list shows: the places of an opened group, else what the map shows and what it
     * cannot draw.
     *
     * @returns {ListState} the state
     */
    function listState() {
        const { focus, selected, listed } = map.place;
        const system = systemOf(focus);
        const onScreen = map.stage.onScreen();
        const { lists, signs } = layers.collect(model);
        return {
            model,
            focus,
            selected,
            loading: system === null ? loader.overview : (loader.systems.get(system) ?? 'waiting'),
            lists,
            signs: stockSigns(signs, model),
            visible: ({ id, drawn }) =>
                listed
                    ? listed.includes(id)
                    : !drawn ||
                      onScreen === null ||
                      onScreen.seen.has(id) ||
                      onScreen.behind.has(id),
            behind: onScreen?.behind,
            search: searchState(),
            offers: goods.shown && { ...goods.shown, ...pending() },
        };
    }

    /** Renders everything that follows the level, the selection and the loading states. */
    function render() {
        map.render(levelHeading({ model, focus: map.place.focus }));
        const state = listState();
        renderCrumbs(crumbs, model, state.focus);
        renderFilter(filterParts, filter, model, systemOf(state.focus));
        heading.textContent = listHeading(state);
        grip.textContent = heading.textContent;
        renderPlaceList(list, state);
        details.show(state.selected);
        panels.follow(state.selected);
        renderNotes(regions, loader, model, [
            { name: mapText('globe'), retry: RETRY_GLOBE, state: map.globe },
            ...stockNotes(layers, stock),
            ...goods.notes,
        ]);
    }

    /**
     * Follows a step on the map: a new level is loaded first, listed from its top and named.
     *
     * @param {MapPlace} before where the member was
     */
    function follow(before) {
        const { focus, listed } = map.place;
        const entered = focus !== before.focus;
        if (entered) {
            map.stage.forget();
            loader.want(systemOf(focus));
            if (listState().loading === 'failed') lowerFullSheet(panels.front);
        }
        if (listed) {
            clearSearch();
            raiseSheet(panel);
        }
        render();
        if (entered) {
            panel.scrollTop = 0;
            list.scrollTop = 0;
            list.querySelector('[aria-current]')?.scrollIntoView({ block: 'nearest' });
        }
        const step = describeStep(before, map.place, (id) => model.objects.get(id)?.name ?? '');
        const said = [entered ? levelHeading(listState()) : '', step].filter(Boolean).join('. ');
        if (said) map.say(said);
    }

    /** Forgets the search. */
    function clearSearch() {
        search = { term: '', area: null };
        searchField.value = '';
    }

    /** Lists what the member typed, without a change of the map, and says how much was found. */
    function runSearch() {
        search = { term: searchField.value.trim(), area: map.place.focus };
        raiseSheet(panel);
        list.scrollTop = 0;
        render();
        window.clearTimeout(sayTimer);
        sayTimer = window.setTimeout(() => {
            if (search.term !== '') map.say(listHeading(listState()));
        }, SAY_DELAY);
    }

    /** Shows and remembers what the member chose in the menu. */
    function applyChoices() {
        storeChoices(storage, choices);
        const view = map.show(choices.view);
        map.stage.showStars(choices.stars);
        renderMenu(menu, {
            views: map.viewNames,
            view,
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
     * Takes a step of the filter, remembers it and shows what it leaves. The step changes neither
     * level nor choice.
     *
     * @param {Event} event the click
     * @returns {boolean} whether it was a step of the filter
     */
    function stepFilter(event) {
        if (!takeFilterStep(filter, event)) return false;
        applyFilter();
        return true;
    }

    /** Remembers the filters, asks for the good they name, and shows and says what they leave. */
    function applyFilter() {
        choices.filter = filter.choices;
        storeChoices(storage, choices);
        goods.want(filter.good);
        followGood();
        sayFilter();
    }

    /** Says what the filters leave. */
    function sayFilter() {
        const state = listState();
        const named = state.focus !== null || state.offers;
        map.say(named ? listHeading(state) : filterButton.getAttribute('aria-label') || '');
    }

    /** Shows the places of the good, and says them once when a new one is answered. */
    function followGood() {
        filter.goodPlaces = goods.places;
        goodPicker.show(filter.good);
        map.stage.forget();
        render();
        const answered = goods.shown?.good ?? null;
        if (answered !== null && answered !== told) sayFilter();
        told = answered;
    }

    /** Loads the 3D drawing when the member chose the view that needs it. */
    function wantGlobe() {
        if (choices.view === GLOBE_VIEW) map.loadGlobe();
    }

    searchField.addEventListener('input', runSearch);
    crumbs.addEventListener('click', (event) => {
        const step = /** @type {Element} */ (event.target).closest('[data-map-level]');
        if (step instanceof HTMLElement) map.go(step.dataset.mapLevel || null);
    });
    const { panel: filterPanel, close: closeFilter } = bindPopover(filterParts.menu);
    filterPanel.addEventListener('click', (event) => {
        const done = /** @type {Element} */ (event.target).closest('[data-map-filter-done]');
        if (done) closeFilter();
        else stepFilter(event);
    });
    filterParts.chips.addEventListener('click', (event) => {
        if (stepFilter(event) && !filter.changed) filterButton.focus();
    });
    list.addEventListener('click', (event) => {
        if (stepFilter(event)) return;
        const row = /** @type {Element} */ (event.target).closest('[data-map-id]');
        const id = row instanceof HTMLElement ? row.dataset.mapId : undefined;
        if (id) map.open(id);
    });
    regions.alerts.addEventListener('click', (event) => {
        const action = /** @type {Element} */ (event.target).closest('[data-map-retry]');
        const what = action instanceof HTMLElement ? action.dataset.mapRetry : undefined;
        if (!what) return;
        const block = blockOf(what);
        if (what === RETRY_ALL) loader.start();
        else if (what === RETRY_GLOBE) map.loadGlobe();
        else if (what === RETRY_GOOD) goods.again();
        else if (block) stock.of(block).load();
        else loader.retry(what);
        /** @type {HTMLElement | null} */ (crumbs.querySelector('[aria-current]'))?.focus();
    });
    bindMenu(menu, {
        onView: (id) => {
            choices.view = id;
            applyChoices();
            wantGlobe();
        },
        onLayer: (id, on) => {
            choices.layers[id] = on;
            layers.switchTo(id, on);
            const block = blockOf(id);
            if (block && on) stock.of(block).load();
            else if (block) stock.of(block).rest();
            applyChoices();
        },
        onStars: (on) => {
            choices.stars = on;
            applyChoices();
        },
    });
    applyChoices();
    wantGlobe();
    readStock();
    loader.start();
}

initStarmap();
