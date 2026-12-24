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
 * Runs the filters of the page (REQ-MAP-023, REQ-MAP-035): takes the steps of panel and chips, asks
 * the backend for the places of a good and for those with stock, and remembers the choices.
 */

import { MapFilter } from '/js/starmap/starmap-filter.js';
import { takeFilterStep } from '/js/starmap/starmap-filter-actions.js';
import { chipsOf, renderFilter } from '/js/starmap/starmap-filter-panel.js';
import { GoodPicker } from '/js/starmap/starmap-good-picker.js';
import { GoodOffers, RETRY_GOOD } from '/js/starmap/starmap-good.js';
import { bindPopover } from '/js/starmap/starmap-popover.js';
import {
    blockOf,
    blocksOn,
    layerOf,
    registerStockLayers,
    stockNotes,
} from '/js/starmap/starmap-stock-layers.js';
import { STOCK_BLOCKS, StockPlaces } from '/js/starmap/starmap-stock-places.js';

/** @import { MapChoices } from '/js/starmap/starmap-choices.js' */
/** @import { Good, GoodAnswer, ShownGood } from '/js/starmap/starmap-good.js' */
/** @import { MapAddress } from '/js/starmap/starmap-address.js' */
/** @import { LayerRegistry } from '/js/starmap/starmap-layers.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { StockBlock } from '/js/starmap/starmap-stock-places.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * The elements of the filters.
 *
 * @typedef {object} FilterParts
 * @property {HTMLElement} menu the button with its panel
 * @property {HTMLElement} chips the row of the chips
 * @property {HTMLSelectElement} good the field for a commodity or item
 * @property {HTMLElement} sides the switch between buying and selling
 */

/**
 * What the filters work on.
 *
 * @typedef {object} FilterSubject
 * @property {StarmapModel} model the loaded objects, which take the filter over
 * @property {LayerRegistry} layers the layers, which get those with stock
 * @property {MapChoices} choices what the browser remembers
 */

/**
 * Asks the backend.
 *
 * @typedef {object} FilterReads
 * @property {(good: Good) => Promise<GoodAnswer | null>} offers reads the places of a good, null for
 *     an unknown one
 * @property {(block: StockBlock) => Promise<ApiDto<'StarmapStockPlacesDto'>>} stock reads the places
 *     of a stock block
 */

/**
 * Hears of the filters.
 *
 * @typedef {object} FilterHandlers
 * @property {() => void} onChange hears that other places show
 * @property {() => void} onChoice hears that a choice has to be remembered
 * @property {() => void} onResult hears that a member has to be told what the filters leave
 * @property {() => void} onUnknown hears that the good of an address does not exist and was dropped
 */

/**
 * What a count set.
 *
 * @typedef {object} PickedFilter
 * @property {string[]} names the filters that were set
 * @property {() => void} undo sets everything as it was before and leads the focus to the filters
 */

/** How long a chip stands out that a count set, in milliseconds. */
const ADDED_FOR = 3_000;

/**
 * Scrolls the row of chips just as far as a part of it needs.
 *
 * @param {Element} part the chip or button
 */
function bringIntoView(part) {
    part.scrollIntoView({ block: 'nearest', inline: 'nearest' });
}

/** Holds the filters with everything they read. */
export class MapFiltering {
    /**
     * @param {FilterParts} parts the elements
     * @param {FilterSubject} subject what the filters work on
     * @param {FilterReads} reads asks the backend
     * @param {FilterHandlers} handlers hears of the filters
     */
    constructor(parts, subject, reads, handlers) {
        this.parts = parts;
        this.subject = subject;
        this.handlers = handlers;
        this.filter = new MapFilter(subject.choices.filter);
        subject.model.filter = this.filter;
        this.stock = new StockPlaces(reads.stock, () => this.followStock());
        registerStockLayers(subject.layers, this.stock);
        this.goods = new GoodOffers(reads.offers, () => this.followGood());
        /**
         * The good whose places were told last.
         *
         * @type {Good | null}
         */
        this.told = null;
        /** Whether both stock blocks are needed, whatever layers are on. */
        this.watched = false;
        /**
         * The names on the chips as last rendered, or null before the first time.
         *
         * @type {string[] | null}
         */
        this.rendered = null;
        /** The names of the filters a count just set. */
        this.added = new Set();
        /** What lets the chips of the last count calm down. */
        this.calm = 0;
        this.picker = new GoodPicker(parts.good, parts.sides, (good) => this.setGood(good));
        this.button = /** @type {HTMLElement} */ (parts.menu.querySelector('[aria-controls]'));
        this.bind();
    }

    /** @returns {ShownGood | null} the good on screen with its offers */
    get offers() {
        return this.goods.shown;
    }

    /** @returns {ReadNote[]} what the map says about the running reads */
    get notes() {
        return [...stockNotes(this.subject.layers, this.stock), ...this.goods.notes];
    }

    /** @returns {string} how many filters are set */
    get summary() {
        return this.button.getAttribute('aria-label') ?? '';
    }

    /**
     * Renders button, chips and panel.
     *
     * @param {string | null} system the star system on screen, or null for the overview
     */
    render(system) {
        const { model, layers } = this.subject;
        const on = blocksOn(layers).map(layerOf);
        renderFilter(this.parts, this.filter, model, system, on, this.added);
        this.showNewChip();
    }

    /** Brings the first chip that was not there at the last rendering into view. */
    showNewChip() {
        const names = chipsOf(this.filter).map(({ text }) => text);
        const added = names.findIndex((name) => !(this.rendered ?? names).includes(name));
        this.rendered = names;
        if (added >= 0) bringIntoView(this.parts.chips.children[added]);
    }

    /**
     * Takes the filters of an address over in place of those that are set. Its kinds and equipment are
     * remembered, a commodity or item is not. An address without filters changes nothing.
     *
     * @param {MapAddress} address the address
     */
    arrive({ choices, good }) {
        if (choices === null) return;
        this.filter.choose(choices);
        const named = choices.equipment.length > 0 || Object.keys(choices.kinds).length > 0;
        if (named) {
            this.subject.choices.filter = choices;
            this.handlers.onChoice();
        }
        this.filter.setGood(good);
        this.goods.want(good);
        this.followGood();
    }

    /** @returns {StockBlock[]} the stock blocks that are on screen */
    get neededStock() {
        return this.watched ? STOCK_BLOCKS : blocksOn(this.subject.layers);
    }

    /** Reads where the stock lies that is on screen. */
    readStock() {
        this.neededStock.forEach((block) => this.stock.of(block).load());
    }

    /**
     * Reads stock on screen again because it changed.
     *
     * @param {StockBlock[]} blocks the blocks it may have changed in
     */
    stockChanged(blocks) {
        this.neededStock
            .filter((block) => blocks.includes(block))
            .forEach((block) => this.stock.of(block).again());
    }

    /** Reads the prices of the good again because they may have changed. */
    pricesChanged() {
        this.goods.again();
    }

    /**
     * Reads both stock blocks while something counts them.
     *
     * @param {boolean} on whether they are counted
     */
    watchStock(on) {
        if (on === this.watched) return;
        this.watched = on;
        const shown = blocksOn(this.subject.layers);
        if (on) this.readStock();
        else {
            STOCK_BLOCKS.filter((block) => !shown.includes(block)).forEach((block) =>
                this.stock.of(block).rest(),
            );
        }
    }

    /**
     * Reads something again that failed.
     *
     * @param {string} what the `retry` of its note
     * @returns {boolean} whether the filters read it
     */
    retry(what) {
        const block = blockOf(what);
        if (block) this.stock.of(block).load();
        else if (what === RETRY_GOOD) this.goods.again();
        return block !== null || what === RETRY_GOOD;
    }

    /**
     * Takes the step of a clicked button.
     *
     * @param {Event} event the click
     * @returns {boolean} whether it was a step of the filters
     */
    step(event) {
        if (!takeFilterStep(this.filter, event)) return false;
        this.apply();
        return true;
    }

    /**
     * Filters by a good, or no longer.
     *
     * @param {Good | null} good the good
     */
    setGood(good) {
        this.filter.setGood(good);
        this.apply();
    }

    /**
     * Takes the step of a clicked count. A source of stock switches its layer on.
     *
     * @param {Event} event the click
     * @returns {PickedFilter | null} what it set, or null when nothing changed
     */
    pick(event) {
        const { filter } = this;
        const { state } = filter;
        const shown = blocksOn(this.subject.layers);
        const before = new Set(chipsOf(filter).map(({ text }) => text));
        if (!takeFilterStep(filter, event)) return null;
        const names = chipsOf(filter)
            .map(({ text }) => text)
            .filter((text) => !before.has(text));
        if (names.length === 0) return null;
        if (filter.source) this.showBlocks([...shown, filter.source.block]);
        this.added = new Set(names);
        this.apply();
        window.clearTimeout(this.calm);
        this.calm = window.setTimeout(() => {
            this.added = new Set();
            this.handlers.onChange();
        }, ADDED_FOR);
        return {
            names,
            undo: () => {
                this.showBlocks(shown);
                filter.restore(state);
                this.apply();
                this.button.focus();
            },
        };
    }

    /** Remembers the filters, asks for the good they name, and shows and tells what they leave. */
    apply() {
        this.subject.choices.filter = this.filter.choices;
        this.handlers.onChoice();
        this.goods.want(this.filter.good);
        this.followStock();
        this.followGood();
        this.handlers.onResult();
    }

    /**
     * Shows or hides a layer and remembers it. The stock of a layer is read once it is on; one that
     * goes off takes a filter by one of its sources with it.
     *
     * @param {string} id the layer
     * @param {boolean} on whether it shows
     */
    switchLayer(id, on) {
        const { filter } = this;
        const { choices, layers } = this.subject;
        choices.layers[id] = on;
        layers.switchTo(id, on);
        const block = blockOf(id);
        if (block) {
            if (on) this.stock.of(block).load();
            else this.stock.of(block).rest();
            if (!on && filter.source?.block === block) filter.setWithStock(filter.withStock);
            this.followStock();
        }
        this.handlers.onChoice();
    }

    /**
     * Switches the stock layers so that exactly some blocks show.
     *
     * @param {StockBlock[]} wanted the blocks
     */
    showBlocks(wanted) {
        const shown = blocksOn(this.subject.layers);
        STOCK_BLOCKS.filter((block) => shown.includes(block) !== wanted.includes(block)).forEach(
            (block) => this.switchLayer(layerOf(block), wanted.includes(block)),
        );
    }

    /**
     * Shows where the stock of the layers that are on lies, and filters by it. While a block was never
     * read the last filter stays.
     */
    followStock() {
        const { filter, stock } = this;
        const shown = blocksOn(this.subject.layers);
        if (shown.length === 0) filter.setWithStock(false);
        stock.source = filter.source;
        if (filter.withStock) filter.stockPlaces = stock.matches(shown) ?? filter.stockPlaces;
        this.handlers.onChange();
    }

    /**
     * Shows the places of the good, and tells them once when a new one is answered. An unknown good is
     * dropped.
     */
    followGood() {
        if (this.goods.unknown) {
            this.filter.setGood(null);
            this.goods.want(null);
            this.handlers.onUnknown();
        }
        this.filter.goodPlaces = this.goods.places;
        this.picker.show(this.filter.good);
        this.handlers.onChange();
        const answered = this.goods.shown?.good ?? null;
        if (answered !== null && answered !== this.told) this.handlers.onResult();
        this.told = answered;
    }

    /**
     * Hands the focus to the button of a chip, or of the last one before it. Without a chip the filter
     * button takes it.
     *
     * @param {number} at the place of the chip in the row, -1 for none
     */
    focusChip(at) {
        const last = chipsOf(this.filter).length - 1;
        const chip = this.parts.chips.children[Math.min(at, last)];
        const remove = /** @type {HTMLElement | null | undefined} */ (
            chip?.querySelector('.filter-chip__remove')
        );
        (remove ?? this.button).focus({ preventScroll: true });
    }

    /** Binds panel and chips. */
    bind() {
        const { panel, close } = bindPopover(this.parts.menu);
        panel.addEventListener('click', (event) => {
            const done = /** @type {Element} */ (event.target).closest('[data-map-filter-done]');
            if (done) close();
            else this.step(event);
        });
        panel.addEventListener('change', (event) => {
            const input = /** @type {HTMLInputElement} */ (event.target);
            if (input.dataset.mapLayer) {
                this.switchLayer(input.dataset.mapLayer, input.checked);
            } else if (input.hasAttribute('data-map-with-stock')) {
                this.filter.setWithStock(input.checked);
                this.apply();
            }
        });
        this.parts.chips.addEventListener('click', (event) => {
            const target = /** @type {Element} */ (event.target).closest('[data-map-filter]');
            const pressed = target instanceof HTMLElement ? target.dataset.mapFilter : null;
            const at = chipsOf(this.filter).findIndex(({ step }) => step === pressed);
            if (this.step(event)) this.focusChip(at);
        });
        this.parts.chips.addEventListener('focusin', (event) => {
            const target = /** @type {Element} */ (event.target);
            if (!target.matches(':focus-visible')) return;
            bringIntoView(target.closest('.filter-chip') ?? target);
        });
    }
}
