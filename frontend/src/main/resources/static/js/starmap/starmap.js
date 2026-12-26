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
 * The starmap page (REQ-MAP-013, REQ-MAP-014, REQ-MAP-025, REQ-MAP-031, REQ-MAP-032, REQ-MAP-033): loads
 * the systems one after the other and keeps address, breadcrumb, place list, details, notes and menu in
 * step with the map.
 */

import { GLOBE_VIEW, MapArea } from '/js/starmap/starmap-area.js';
import { AddressBar } from '/js/starmap/starmap-address-bar.js';
import { DetailsAdditions } from '/js/starmap/starmap-additions.js';
import { AreaDetails } from '/js/starmap/starmap-area-details.js';
import { readChoices, storeChoices } from '/js/starmap/starmap-choices.js';
import { ChosenRow } from '/js/starmap/starmap-chosen-row.js';
import { renderCrumbs } from '/js/starmap/starmap-crumbs.js';
import { FIRST_TAB, PlaceDetails } from '/js/starmap/starmap-details.js';
import { MapExtensions } from '/js/starmap/starmap-extensions.js';
import { MapFiltering } from '/js/starmap/starmap-filtering.js';
import { LayerRegistry } from '/js/starmap/starmap-layers.js';
import { levelHeading, listHeading, renderPlaceList } from '/js/starmap/starmap-list.js';
import { joinRoom } from '/js/starmap/starmap-live-rooms.js';
import { StarmapLoader } from '/js/starmap/starmap-loader.js';
import { Measuring } from '/js/starmap/starmap-measuring.js';
import { bindMenu, renderMenu } from '/js/starmap/starmap-menu.js';
import { MapMessage } from '/js/starmap/starmap-message.js';
import { isEnterable, isPlace, StarmapModel } from '/js/starmap/starmap-model.js';
import { renderNotes, RETRY_ALL, RETRY_GLOBE } from '/js/starmap/starmap-notes.js';
import { overviewTab } from '/js/starmap/starmap-overview-tab.js';
import { SidePanels } from '/js/starmap/starmap-panels.js';
import {
    PAGE_URL,
    readObject,
    readOffers,
    readOverview,
    readStockPlaces,
    readSystem,
} from '/js/starmap/starmap-reads.js';
import { MapRead } from '/js/starmap/starmap-read.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { findPlaces } from '/js/starmap/starmap-search.js';
import { lowerFullSheet, raiseSheet } from '/js/starmap/starmap-sheet.js';
import { ShopsTab } from '/js/starmap/starmap-shops-tab.js';
import { stockSigns } from '/js/starmap/starmap-signs.js';
import { StockTab } from '/js/starmap/starmap-stock-tab.js';
import { STOCK_BLOCKS } from '/js/starmap/starmap-stock-places.js';
import { MapTarget, RETRY_TARGET } from '/js/starmap/starmap-target.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { TradeTab } from '/js/starmap/starmap-trade-tab.js';
import { MapUpdates, RETRY_UPDATES } from '/js/starmap/starmap-updates.js';
import { describeStep } from '/js/starmap/starmap-voice.js';

/** @import { ListState } from '/js/starmap/starmap-list.js' */
/** @import { Pending, SearchState } from '/js/starmap/starmap-search-list.js' */
/** @import { WrittenAddress } from '/js/starmap/starmap-address.js' */
/** @import { MapOverview, MapSystemAnswer } from '/js/starmap/starmap-model.js' */
/** @import { MapPlace } from '/js/starmap/starmap-navigator.js' */
/** @import { StockBlock } from '/js/starmap/starmap-stock-places.js' */
/** @import { ObjectAddress } from '/js/starmap/starmap-target.js' */

/** How long the list waits for a moving map to rest, in milliseconds. */
const LIST_DELAY = 90;

/** How long a press on the list may take before it moves, in milliseconds. */
const TAP_DELAY = 300;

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
    const panel = pageElement('starmap-places');
    const detailsPanel = pageElement('starmap-details');
    const heading = pageElement('starmap-list-heading');
    const grip = pageElement('starmap-list-grip');
    const list = pageElement('starmap-list');
    const searchField = /** @type {HTMLInputElement} */ (pageElement('starmap-search'));
    const regions = {
        status: pageElement('starmap-status'),
        alerts: pageElement('starmap-alerts'),
        map: pageElement('starmap-canvas'),
    };

    const storage = () => window.localStorage;
    const choices = readChoices(storage);
    const layers = new LayerRegistry();
    Object.entries(choices.layers).forEach(([id, on]) => layers.switchTo(id, on));

    const model = new StarmapModel();
    const message = new MapMessage(pageElement('starmap-message'), pageElement('starmap-canvas'));
    const filtering = new MapFiltering(
        {
            menu: pageElement('starmap-filter'),
            chips: pageElement('starmap-chips'),
            good: /** @type {HTMLSelectElement} */ (pageElement('starmap-good')),
            sides: pageElement('starmap-sides'),
        },
        { model, layers, choices },
        {
            offers: readOffers,
            stock: readStockPlaces,
        },
        {
            onChange: () => {
                map.stage.forget();
                openArea();
                render();
            },
            onChoice: () => {
                message.clear();
                applyChoices();
            },
            onResult: () => {
                const state = listState();
                const named = state.focus !== null || state.offers !== null;
                map.say(named ? listHeading(state) : filtering.summary);
            },
            onUnknown: () => message.show(mapText('good.notFound')),
        },
    );
    const chosenRow = new ChosenRow(list, panel);
    let listTimer = 0;
    let sayTimer = 0;
    /** What is searched, and the area that was on screen when it was typed. */
    let search = { term: '', area: /** @type {string | null} */ (null) };

    const loader = new StarmapLoader({
        readOverview,
        readSystem,
        onOverview: (overview) => {
            model.setOverview(overview);
            measuring.compare();
        },
        onSystem: (system) => {
            model.setSystem(system);
            map.stage.forget();
            measuring.compare();
        },
        onState: render,
    });
    const addressBar = new AddressBar(({ object, tab }) => {
        const { search: query } = window.location;
        message.clear();
        if (object === null) byItself(() => map.go(null));
        else target.seek(object, tab);
        extensions.arrive(query, true);
        render();
    });
    const linked = addressBar.address;
    /** Whether the map moves without a step of the member. */
    let moves = false;
    const target = new MapTarget(locate, {
        onState: render,
        onOpen: openLinked,
        onMissing: () => {
            addressBar.settle(address().object);
            message.show(mapText('notFound'));
        },
    });
    const updates = new MapUpdates({
        readOverview,
        readSystem,
        known: () =>
            new Map([...model.systems.keys()].map((id) => [id, model.checksums.get(id) ?? null])),
        onState: render,
        onApply: takeUpdates,
    });
    const hint = pageElement('starmap-updates');
    const map = new MapArea(
        {
            canvas: /** @type {SVGSVGElement} */ (
                /** @type {unknown} */ (pageElement('starmap-canvas'))
            ),
            backdrop: /** @type {HTMLCanvasElement} */ (pageElement('starmap-globe')),
            controls: pageElement('starmap-controls'),
            buttons: [
                'starmap-controls',
                'starmap-menu',
                'starmap-measure-toggle',
                'starmap-filter',
            ].map(pageElement),
            chips: pageElement('starmap-chips'),
            up: pageElement('starmap-up'),
            voice: pageElement('starmap-voice'),
        },
        model,
        layers,
        {
            onStep: follow,
            onShown: () => {
                window.clearTimeout(listTimer);
                listTimer = window.setTimeout(() => {
                    renderPlaceList(list, listState());
                    chosenRow.settle();
                }, LIST_DELAY);
            },
            onGlobe: applyChoices,
        },
    );

    const detailsParts = {
        panel: detailsPanel,
        head: pageElement('starmap-details-head'),
        tabs: pageElement('starmap-details-tabs'),
        note: pageElement('starmap-details-note'),
        body: pageElement('starmap-details-body'),
    };
    const area = new AreaDetails(
        {
            ...detailsParts,
            goods: pageElement('starmap-area-goods'),
            good: /** @type {HTMLSelectElement} */ (pageElement('starmap-area-good')),
        },
        model,
        filtering.stock,
        readOffers,
        {
            onChange: render,
            onCount: (event) => {
                const picked = filtering.pick(event);
                if (picked === null) return;
                map.deselect();
                message.show(mapText('filter.set', picked.names.join(', ')), picked.undo);
            },
            onGood: (good) =>
                filtering.setGood(good && { ...good, side: model.filter.good?.side ?? 'BUY' }),
            onPlace: (id) => map.open(id),
            onRetry: () => filtering.readStock(),
        },
    );
    const additions = new DetailsAdditions();
    const details = new PlaceDetails(
        detailsParts,
        model,
        [
            overviewTab,
            new TradeTab(additions),
            new ShopsTab((text) => map.say(text)),
            new StockTab(),
        ],
        {
            onClose: () => map.deselect(),
            onTab: showAddress,
            onMeasure: (id) => measuring.start(id),
        },
        additions,
    );
    const measuring = new Measuring(
        {
            page: pageElement('starmap'),
            list: panel,
            search: searchField,
            toggle: pageElement('starmap-measure-toggle'),
            section: pageElement('starmap-measure'),
            body: pageElement('starmap-measure-body'),
            fields: {
                ship: /** @type {HTMLSelectElement} */ (pageElement('starmap-measure-ship')),
                driveField: pageElement('starmap-measure-drive-field'),
                drive: /** @type {HTMLSelectElement} */ (pageElement('starmap-measure-drive')),
                note: pageElement('starmap-measure-ship-note'),
                avoid: /** @type {HTMLInputElement} */ (pageElement('starmap-measure-avoid')),
                avoidHint: pageElement('starmap-measure-avoid-hint'),
            },
        },
        {
            map,
            model,
            loader,
            layers,
            url: `${PAGE_URL}/measurements`,
            choice: choices.measure,
            save: () => storeChoices(storage, choices),
            render,
            onStart: () => extensions.measured(),
            onPoint: () => {
                if (search.term === '') return;
                clearSearch();
                list.scrollTop = 0;
            },
        },
    );
    const extensions = new MapExtensions({
        model,
        addLayer: (layer) => layers.register(layer),
        addDetails: (addition) => additions.add(addition),
        complete: () => loader.complete(),
        measuring: () => measuring.active,
        endMeasuring: () => measuring.end(),
        enter: (level) => byItself(() => map.go(level)),
        open: (id) => map.open(id),
        look: (id) => map.look(id),
        show: (text) => message.show(text),
        say: (text) => map.say(text),
        focus: () => pageElement('starmap-canvas').focus(),
        render,
        write: updateRegion,
        join: joinRoom,
        reading: (read, onState) => new MapRead(read, onState),
    });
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

    /** Reads the stock on screen again, some of which has no other way to stay current. */
    function refresh() {
        details.refresh();
        filtering.readStock();
        updates.lookAfterFailure();
    }

    /**
     * Reads stock on screen again because it changed.
     *
     * @param {StockBlock[]} blocks the blocks it may have changed in
     */
    function followStock(blocks) {
        details.follow('stock');
        filtering.stockChanged(blocks);
    }

    /** Reads the prices on screen again because they may have changed. */
    function followPrices() {
        details.follow('prices');
        filtering.pricesChanged();
        area.refresh();
    }

    /** Joins the rooms in which others announce their changes. */
    function joinRooms() {
        joinRoom('catalogue', {
            catalogue: followPrices,
            starmap: () => {
                if (loader.overview === 'ready') updates.look();
            },
        });
        joinRoom('inventory', { stock: () => followStock(STOCK_BLOCKS) });
        joinRoom('refinery', { queue: () => followStock(STOCK_BLOCKS) });
        const { hangarTopic } = pageElement('starmap').dataset;
        if (hangarTopic) joinRoom(hangarTopic, { ships: () => followStock(['OWN']) });
    }

    /**
     * Takes changed star systems over. Level, selection, tab and filters stay, unless what they show is
     * gone.
     *
     * @param {MapOverview} overview the overview
     * @param {MapSystemAnswer[]} systems the changed star systems
     */
    function takeUpdates(overview, systems) {
        const { focus, selected } = map.place;
        const home = systemOf(focus);
        loader.adopt(
            overview.systems.map(({ id }) => id),
            systems.map(({ id }) => id),
        );
        model.setOverview(overview);
        systems.forEach((system) => model.setSystem(system));
        measuring.follows();
        map.stage.forget();
        details.follow(null);
        const has = (/** @type {string} */ id) => model.pathTo(id).length > 0;
        if (focus !== null && !has(focus)) {
            byItself(() => map.go(home !== null && has(home) ? home : null));
        } else if (selected !== null && !has(selected)) {
            byItself(() => map.deselect());
        }
        map.say(mapText('updates.shown'));
    }

    /**
     * Finds an object among the loaded ones, else asks the server.
     *
     * @param {string} id its present or a former id
     * @returns {Promise<ObjectAddress | null>} where it lies, or null when the map does not have it
     */
    async function locate(id) {
        return model.pathTo(id).length > 0 ? { id, systemId: systemOf(id) ?? id } : readObject(id);
    }

    /**
     * Moves the map without a step of the member, which neither gives a wanted object up nor adds to
     * the history.
     *
     * @param {() => void} move the movement
     */
    function byItself(move) {
        moves = true;
        move();
        moves = false;
        addressBar.settle(address().object);
        render();
    }

    /**
     * Opens what an address names. While measuring it is only brought into view, because a choice
     * would extend the measurement.
     *
     * @param {string} id the object
     * @param {string | null} tab the tab, or null when it names none
     */
    function openLinked(id, tab) {
        byItself(() => {
            const object = model.objects.get(id);
            if (measuring.active && object && !isEnterable(object)) {
                map.look(id);
                return;
            }
            if (map.place.focus !== id) map.open(id);
            else if (tab === null) map.deselect();
            if (tab === null || measuring.active) return;
            const { focus, selected } = map.place;
            if (focus === id && selected !== id) map.open(id);
            details.open(tab);
        });
    }

    /** @returns {WrittenAddress} what the address says about the map as it is */
    function address() {
        const { focus, selected } = map.place;
        const { choices: filters, good } = model.filter;
        const tab = selected === null ? null : (details.current()?.id ?? null);
        return {
            object: selected ?? focus,
            tab: selected === focus && selected !== null ? FIRST_TAB : tab,
            choices: filters,
            good,
            added: extensions.address,
        };
    }

    /** Shows where the member is in the address, unless the map is on its way to an object. */
    function showAddress() {
        if (!moves && !target.pending) addressBar.show(address());
    }

    /** Opens the details of the level on screen when it is the chosen one, else closes them. */
    function openArea() {
        const { focus, selected } = map.place;
        const chosen = selected === focus ? focus : null;
        area.open(chosen, model.filter.good);
        filtering.watchStock(chosen !== null);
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
        const hits = found.filter(({ object }) => !isPlace(object) || model.filter.matches(object));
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
            grouped: listed !== null,
            behind: onScreen?.behind,
            search: searchState(),
            offers: filtering.offers && { ...filtering.offers, ...pending() },
        };
    }

    /** Renders everything that follows the level, the selection and the loading states. */
    function render() {
        model.bringForward(layers.collect(model));
        const { focus } = map.place;
        filtering.render(systemOf(focus));
        map.render(levelHeading({ model, focus }));
        const state = listState();
        renderCrumbs(crumbs, model, focus);
        heading.textContent = listHeading(state);
        grip.textContent = measuring.active
            ? measuring.heading()
            : (extensions.heading ?? heading.textContent);
        measuring.render();
        markSearching();
        renderPlaceList(list, state);
        details.show(state.selected === state.focus ? null : state.selected);
        area.render();
        panels.follow(state.selected);
        renderNotes(regions, loader, model, [
            { name: mapText('globe'), retry: RETRY_GLOBE, state: map.globe },
            ...filtering.notes,
            ...target.notes,
            ...updates.notes,
            ...extensions.notes,
        ]);
        const news = updates.waiting;
        if (news && hint.hidden) map.say(mapText('updates'));
        hint.hidden = !news;
        target.follow(model);
        extensions.render();
        showAddress();
    }

    /**
     * Follows a step on the map: a new level is loaded first, listed from its top and named.
     *
     * @param {MapPlace} before where the member was
     */
    function follow(before) {
        const { focus, selected, listed } = map.place;
        if (!moves) {
            message.clear();
            target.forget();
            extensions.moved();
        }
        openArea();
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
        }
        if (entered || selected !== before.selected) chosenRow.want();
        const step = describeStep(before, map.place, (id) => model.pathTo(id).at(-1)?.name ?? '');
        const said = [entered ? levelHeading(listState()) : '', step, measuring.takeNews()]
            .filter(Boolean)
            .join('. ');
        if (said) map.say(said);
    }

    /** Tells the sheet whether the member searches, so whether the search has the focus or a term. */
    function markSearching() {
        const searching = search.term !== '' || document.activeElement === searchField;
        panel.dataset.searching = String(searching);
    }

    /** Forgets the search. */
    function clearSearch() {
        search = { term: '', area: null };
        searchField.value = '';
    }

    /** Lists what the member typed, without a change of the map, and says how much was found. */
    function runSearch() {
        search = { term: searchField.value.trim(), area: map.place.focus };
        markSearching();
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
            layers: layers.layers
                .filter(({ fixed }) => !fixed)
                .map((layer) => ({
                    id: layer.id,
                    name: layer.name,
                    on: layers.isOn(layer),
                })),
            stars: choices.stars,
        });
        render();
    }

    /** Loads the 3D drawing when the member chose the view that needs it. */
    function wantGlobe() {
        if (choices.view === GLOBE_VIEW) map.loadGlobe();
    }

    searchField.addEventListener('input', runSearch);
    searchField.addEventListener('focus', markSearching);
    // The list moves once the tap that took the focus has reached its row.
    searchField.addEventListener('blur', () => window.setTimeout(render, TAP_DELAY));
    crumbs.addEventListener('click', (event) => {
        const step = /** @type {Element} */ (event.target).closest('[data-map-level]');
        if (step instanceof HTMLElement) map.go(step.dataset.mapLevel || null);
    });
    list.addEventListener('click', (event) => {
        if (filtering.step(event)) return;
        const row = /** @type {Element} */ (event.target).closest('[data-map-id]');
        const id = row instanceof HTMLElement ? row.dataset.mapId : undefined;
        if (id) map.open(id);
    });
    regions.alerts.addEventListener('click', (event) => {
        const action = /** @type {Element} */ (event.target).closest('[data-map-retry]');
        const what = action instanceof HTMLElement ? action.dataset.mapRetry : undefined;
        if (!what) return;
        if (what === RETRY_ALL) loader.start();
        else if (what === RETRY_GLOBE) map.loadGlobe();
        else if (what === RETRY_TARGET) target.again();
        else if (what === RETRY_UPDATES) updates.apply();
        else if (!filtering.retry(what) && !extensions.retry(what)) loader.retry(what);
        /** @type {HTMLElement | null} */ (crumbs.querySelector('[aria-current]'))?.focus();
    });
    bindMenu(menu, {
        onView: (id) => {
            choices.view = id;
            applyChoices();
            wantGlobe();
        },
        onLayer: (id, on) => filtering.switchLayer(id, on),
        onStars: (on) => {
            choices.stars = on;
            applyChoices();
        },
    });
    hint.addEventListener('click', () => {
        updates.apply();
        pageElement('starmap-canvas').focus();
    });
    if (linked.object !== null) target.seek(linked.object, linked.tab);
    filtering.arrive(linked);
    extensions.arrive(window.location.search, false);
    applyChoices();
    wantGlobe();
    measuring.resume();
    filtering.readStock();
    joinRooms();
    loader.start();
}

initStarmap();
