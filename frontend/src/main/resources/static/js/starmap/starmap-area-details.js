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
 * The details of a celestial body or star system (REQ-MAP-019): how many places of each kind, with
 * each equipment and with stock lie there, and the best prices of one commodity. The counts ignore the
 * filters; choosing one sets the matching filter.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { countTile } from '/js/starmap/starmap-count-tile.js';
import { detailsHead } from '/js/starmap/starmap-details-head.js';
import { ALL_EQUIPMENT } from '/js/starmap/starmap-equipment.js';
import { filterStep } from '/js/starmap/starmap-filter-actions.js';
import { GoodField } from '/js/starmap/starmap-good-field.js';
import { GoodOffers } from '/js/starmap/starmap-good.js';
import { ALL_KINDS } from '/js/starmap/starmap-kinds.js';
import { LiveRows, UPDATED } from '/js/starmap/starmap-live-rows.js';
import { retryNote, waitNote } from '/js/starmap/starmap-load-notes.js';
import { isMeasurable } from '/js/starmap/starmap-measurement.js';
import { isPlace } from '/js/starmap/starmap-model.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { offerPrice } from '/js/starmap/starmap-offer-price.js';
import { objectRow, pathOf, systemRow } from '/js/starmap/starmap-rows.js';
import { STOCK_BLOCKS } from '/js/starmap/starmap-stock-places.js';
import { countText, mapText } from '/js/starmap/starmap-text.js';
import { applyTones } from '/js/starmap/starmap-tones.js';
import { reportText } from '/js/starmap/starmap-values.js';

/** @import { FoundGood } from '/js/starmap/starmap-good-field.js' */
/** @import { Good, GoodAnswer, PlaceOffer } from '/js/starmap/starmap-good.js' */
/** @import { LiveRow } from '/js/starmap/starmap-live-rows.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { ReadState } from '/js/starmap/starmap-read.js' */
/** @import { StockPlaces } from '/js/starmap/starmap-stock-places.js' */

/**
 * The elements of the details.
 *
 * @typedef {object} AreaParts
 * @property {HTMLElement} head the head
 * @property {HTMLElement} tabs the row of tabs, which an area does not have
 * @property {HTMLElement} goods the part with the field for a commodity
 * @property {HTMLSelectElement} good the field
 * @property {HTMLElement} body the part below
 */

/**
 * Hears what a member does.
 *
 * @typedef {object} AreaHandlers
 * @property {() => void} onChange hears that a price was read
 * @property {(event: Event) => void} onCount hears of a click on a count
 * @property {(good: FoundGood | null) => void} onGood takes the chosen commodity
 * @property {(id: string) => void} onPlace hears that a place was chosen
 * @property {() => void} onRetry hears that the stock is to be read again
 */

/**
 * What a source of stock holds in the area.
 *
 * @typedef {object} StockLine
 * @property {string} step the step of the filter that leaves its places
 * @property {string} section the source
 * @property {number} entries how many entries lie in the area
 * @property {number} places at how many places
 */

/** What a member can do with a commodity, each with its text. */
const TRADE_SIDES = /** @type {const} */ (['BUY', 'SELL']);

/** The data attribute of the button that reads what failed again. */
const AREA_RETRY = krtHtml`data-area-retry`;

/** Shows the details of one area. */
export class AreaDetails {
    /**
     * @param {AreaParts} parts the elements
     * @param {StarmapModel} model the loaded objects
     * @param {StockPlaces} stock the places with stock
     * @param {(good: Good) => Promise<GoodAnswer | null>} readOffers reads the places of a good
     * @param {AreaHandlers} handlers hears what a member does
     */
    constructor(parts, model, stock, readOffers, handlers) {
        this.parts = parts;
        this.model = model;
        this.stock = stock;
        /** @type {string | null} */
        this.id = null;
        this.prices = {
            BUY: new GoodOffers(readOffers, handlers.onChange),
            SELL: new GoodOffers(readOffers, handlers.onChange),
        };
        this.sources = new LiveRows(handlers.onChange);
        this.field = new GoodField(parts.good, ['commodity'], () =>
            handlers.onGood(this.field.good),
        );
        parts.body.addEventListener('click', (event) => {
            if (this.id === null) return;
            const target = /** @type {Element} */ (event.target);
            const place = target.closest('[data-map-id]');
            if (place instanceof HTMLElement && place.dataset.mapId) {
                handlers.onPlace(place.dataset.mapId);
            } else if (target.closest('[data-area-retry]')) {
                this.refresh();
                handlers.onRetry();
            } else {
                handlers.onCount(event);
            }
        });
    }

    /**
     * Opens an area from its top, or closes it, and asks for the prices of a commodity.
     *
     * @param {string | null} id the star system, planet or moon, or null for none
     * @param {Good | null} good the good of the filter
     */
    open(id, good) {
        if (id !== this.id) {
            this.id = id;
            this.sources.forget();
            this.parts.body.scrollTop = 0;
        }
        const wanted = id !== null && good?.type === 'commodity' ? good : null;
        for (const side of TRADE_SIDES) this.prices[side].want(wanted && { ...wanted, side });
    }

    /** Reads the prices again. */
    refresh() {
        for (const side of TRADE_SIDES) this.prices[side].again();
    }

    /** Renders the area on screen. */
    render() {
        const { model, id } = this;
        const { head, tabs, goods, body } = this.parts;
        goods.hidden = id === null;
        if (id === null) return;
        const places = [...model.objects.values()].filter(
            (object) => isPlace(object) && model.liesIn(object.id, id),
        );
        tabs.hidden = true;
        if (updateRegion(head, areaHead(model, id, places.length))) applyTones(head);
        const { wanted } = this.prices.BUY;
        this.field.show(wanted);
        const busy = [...this.priceNews, ...this.stockNews].includes('loading');
        body.setAttribute('aria-busy', String(busy));
        updateRegion(
            body,
            krtHtml`${this.priceSection(places)}<p class="place-facts form-hint">${mapText(
                'area.hint',
            )}</p>${countSections(places)}${this.stockSection(places)}`,
        );
    }

    /** @returns {(ReadState | null)[]} what the member has to hear of the reads of the prices */
    get priceNews() {
        return TRADE_SIDES.map((side) => this.prices[side].reading?.news ?? null);
    }

    /** @returns {(ReadState | null)[]} what the member has to hear of the reads of the stock */
    get stockNews() {
        return STOCK_BLOCKS.map((block) => this.stock.of(block).news);
    }

    /**
     * Renders the best price of each side for the wanted commodity, never one of the commodity before.
     * An expired or unknown one is never the best.
     *
     * @param {MapObject[]} places the places of the area
     * @returns {KrtHtml} the section, empty without a commodity
     */
    priceSection(places) {
        const { wanted } = this.prices.BUY;
        if (wanted === null) return krtHtml``;
        const here = new Map(places.map((place) => [place.id, place]));
        const rows = TRADE_SIDES.flatMap((side) => {
            const shown = this.prices[side].current;
            const best = shown?.answer.offers?.find(
                ({ placeId, price, age }) =>
                    here.has(placeId ?? '') && price != null && age !== 'EXPIRED',
            );
            const offer = shown?.rows.find(({ row }) => row === best);
            const place = here.get(best?.placeId ?? '');
            return offer && place ? [priceRow(side, place, offer)] : [];
        });
        const news = this.priceNews;
        const quiet = news.every((state) => state === null);
        const name = wanted.name || this.prices.SELL.wanted?.name || mapText('good.unnamed');
        return krtHtml`<h3 class="place-list__title">${mapText('area.prices', name)}</h3>${
            rows.length > 0
                ? krtHtml`<p class="place-facts form-hint">${mapText('area.pricesHint')}</p><ul class="place-list">${rows}</ul>`
                : ''
        }${newsNote(news)}${
            rows.length === 0 && quiet
                ? krtHtml`<p class="empty-state">${mapText('area.noPrice', name)}</p>`
                : ''
        }`;
    }

    /**
     * Renders the entries and places of each source of stock. A source without stock in the area is not
     * named.
     *
     * @param {MapObject[]} places the places of the area
     * @returns {KrtHtml} the section, empty without stock
     */
    stockSection(places) {
        const here = new Set(places.map(({ id }) => id));
        const found = STOCK_BLOCKS.flatMap((block) =>
            (this.stock.of(block).answer?.sections ?? []).flatMap(
                ({ section = '', places = [] }) => {
                    const held = places.filter(({ placeId }) => here.has(placeId ?? ''));
                    const entries = held.reduce((sum, { entries = 0 }) => sum + entries, 0);
                    const step = filterStep('from', block, section);
                    return held.length === 0
                        ? []
                        : [{ step, section, entries, places: held.length }];
                },
            ),
        );
        const lines = this.sources.arrange(
            found,
            ({ step }) => step,
            ({ entries, places }) => [`${entries} ${places}`],
        );
        const news = this.stockNews;
        if (lines.length === 0 && news.every((state) => state === null)) return krtHtml``;
        return krtHtml`<h3 class="place-list__title">${mapText('tab.stock')}</h3>${
            lines.length > 0 ? krtHtml`<ul class="place-list">${lines.map(stockLine)}</ul>` : ''
        }${newsNote(news)}`;
    }
}

/**
 * Renders the head of an area.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string} id the star system, planet or moon
 * @param {number} count how many places lie there
 * @returns {KrtHtml} the head
 */
function areaHead(model, id, count) {
    const object = model.objects.get(id);
    const row = object ? objectRow({ model, selected: null }, object) : systemRow(model, id);
    return detailsHead({
        row,
        name: row.name,
        facts: [
            row.sub,
            ...(object ? pathOf(model, object) : []),
            countText('place', 'places', count),
        ],
        from: isMeasurable(object) ? id : null,
    });
}

/**
 * Renders the counts by kind and by equipment. What does not occur is left out.
 *
 * @param {MapObject[]} places the places of the area
 * @returns {KrtHtml} the sections
 */
function countSections(places) {
    const kinds = ALL_KINDS.map((kind) => ({
        name: mapText(`kinds.${kind}`),
        step: filterStep('only', kind),
        count: places.filter((place) => place.kind === kind).length,
    }));
    const equipment = ALL_EQUIPMENT.map((part) => ({
        name: mapText(`equipment.${part}`),
        step: filterStep('want', part),
        count: places.filter((place) => place.equipment.has(part)).length,
    }));
    return krtHtml`${[
        { title: mapText('filter.kindsTitle'), tiles: kinds },
        { title: mapText('equipment'), tiles: equipment },
    ].map(({ title, tiles }) => {
        const found = tiles.filter(({ count }) => count > 0);
        return found.length === 0
            ? ''
            : krtHtml`<h3 class="place-list__title">${title}</h3><ul class="count-tiles place-facts">${found.map(countTile)}</ul>`;
    })}`;
}

/**
 * Renders a source of stock.
 *
 * @param {LiveRow<StockLine>} line the source and whether its counts just changed
 * @returns {KrtHtml} the row
 */
function stockLine({ row: { step, section, entries, places }, changed: [isNew] }) {
    const where = mapText(
        'area.at',
        countText('area.entry', 'area.entries', entries),
        countText('area.atPlace', 'area.atPlaces', places),
    );
    return krtHtml`<li><button type="button" class="master-row" data-map-filter="${step}"><span class="place-list__main">${mapText(
        `stock.${section}`,
    )}<span class="place-list__sub${isNew ? UPDATED : ''}">${where}</span></span><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-filter"></use></svg></button></li>`;
}

/**
 * Renders the best price of a side.
 *
 * @param {'BUY' | 'SELL'} side what the member would do
 * @param {MapObject} place the place
 * @param {LiveRow<PlaceOffer>} offer its offer and which of its prices just changed
 * @returns {KrtHtml} the row
 */
function priceRow(side, place, offer) {
    const { age = 'FRESH', reportedAt } = offer.row;
    return krtHtml`<li><button type="button" class="master-row" data-map-id="${place.id}"><span class="place-list__main">${place.name}<span class="place-list__sub">${mapText(
        `area.${side}`,
    )}</span></span><span class="place-list__value">${offerPrice(
        offer,
        reportText(age, reportedAt),
    )}</span></button></li>`;
}

/**
 * Says that a part is being read, was refused by the budget or could not be read.
 *
 * @param {(ReadState | null)[]} news the states of its reads
 * @returns {KrtHtml} the note, empty when all are there
 */
function newsNote(news) {
    if (news.includes('failed')) return retryNote(AREA_RETRY);
    if (news.includes('limited')) return krtHtml`<p class="empty-state">${mapText('limited')}</p>`;
    return news.includes('loading') ? waitNote() : krtHtml``;
}
