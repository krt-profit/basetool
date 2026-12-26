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
 * The symbol that opens the starmap at a place, behind the names a script renders (REQ-MAP-034), as
 * `starmap/fragments/place-map` does for the server's. The map itself says which objects it shows,
 * so a hidden object gets no symbol.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';

const MAP_URL = '/starmap';

/** The most objects one read may ask for. */
const IDS_PER_READ = 100;

/**
 * The symbol each place got.
 *
 * @type {WeakMap<HTMLElement, { objectId: string, markup: string }>}
 */
const writtenSymbols = new WeakMap();

/**
 * The last call that asked for each place; only its answer counts.
 *
 * @type {WeakMap<HTMLElement, object>}
 */
const lastCalls = new WeakMap();

/**
 * How the symbols of a list lead to the map.
 *
 * @typedef {object} MapSymbol
 * @property {'overview' | 'trade' | 'shops' | 'stock'} tab the tab the place opens on
 * @property {string} label what the symbol is called, `{0}` standing for the place
 */

/**
 * Renders the room for a symbol, without the name.
 *
 * @param {string} name the name the symbol is called after
 * @param {string} objectId the map object
 * @returns {KrtHtml} the markup
 */
export function mapRoom(name, objectId) {
    return krtHtml`<span data-map-object="${objectId}" data-map-name="${name}"></span>`;
}

/**
 * Renders a name with room for its symbol.
 *
 * @param {string} name the name
 * @param {string | null | undefined} objectId the map object, or none for an unlinked row
 * @returns {KrtHtml} the markup
 */
export function mapName(name, objectId) {
    if (!objectId) return krtHtml`${name}`;
    return krtHtml`<span class="place-name">${name}${mapRoom(name, objectId)}</span>`;
}

/**
 * Renders the symbol of a place.
 *
 * @param {string} objectId the map object
 * @param {string} name the name the row shows
 * @param {MapSymbol} symbol where it leads and what it is called
 * @returns {KrtHtml} the link
 */
function symbolOf(objectId, name, { tab, label: pattern }) {
    const label = pattern.replace('{0}', () => name);
    const href = `${MAP_URL}?${new URLSearchParams({ object: objectId, tab })}`;
    return krtHtml`<a class="place-map" data-testid="place-map" href="${href}" aria-label="${label}" title="${label}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-starmap"/></svg></a>`;
}

/**
 * Asks the map which objects it shows, in as many reads as their number takes.
 *
 * @param {string[]} ids the objects
 * @returns {Promise<Set<string>>} those it shows, without the objects of a read that failed
 */
async function readShown(ids) {
    const parts = [];
    for (let at = 0; at < ids.length; at += IDS_PER_READ) {
        parts.push(ids.slice(at, at + IDS_PER_READ));
    }
    /** @type {string[][]} */
    const answers = await Promise.all(
        parts.map((part) => {
            const query = new URLSearchParams(part.map((id) => ['id', id]));
            return krtFetch.getJson(`${MAP_URL}/shown?${query}`).catch(() => []);
        }),
    );
    return new Set(answers.flat());
}

/**
 * Returns the object a place stands for.
 *
 * @param {HTMLElement} place the room for a symbol
 * @returns {string} its id
 */
function objectOf(place) {
    return place.dataset.mapObject || '';
}

/**
 * Takes the symbol out of a place.
 *
 * @param {HTMLElement} place the room for a symbol
 */
function removeSymbol(place) {
    if (place.hasChildNodes()) krtHtml.set(place, '');
    writtenSymbols.delete(place);
}

/**
 * Puts the symbol into a place, unless the same one stands there and may hold the focus.
 *
 * @param {HTMLElement} place the room for a symbol
 * @param {MapSymbol} symbol where it leads and what it is called
 */
function writeSymbol(place, symbol) {
    const objectId = objectOf(place);
    const link = symbolOf(objectId, place.dataset.mapName || '', symbol);
    const markup = String(link);
    if (place.hasChildNodes() && writtenSymbols.get(place)?.markup === markup) return;
    krtHtml.set(place, link);
    writtenSymbols.set(place, { objectId, markup });
}

/**
 * Asks the map which of the rendered objects it shows and gives those their symbol. A place whose
 * symbol leads to another object loses it at once, and one the map does not show or does not answer
 * for stands without. Call it again after every redraw.
 *
 * @param {Element | null} root the list or row
 * @param {MapSymbol} symbol where the symbols lead and what they are called
 * @returns {Promise<void>} settles once the symbols stand
 */
export async function showMapSymbols(root, symbol) {
    const places = root
        ? Array.from(
              /** @type {NodeListOf<HTMLElement>} */ (root.querySelectorAll('[data-map-object]')),
          )
        : [];
    if (places.length === 0) return;
    const call = {};
    const asked = new Map(places.map((place) => [place, objectOf(place)]));
    for (const [place, objectId] of asked) {
        lastCalls.set(place, call);
        if (writtenSymbols.get(place)?.objectId !== objectId) removeSymbol(place);
    }
    const shown = await readShown([...new Set(asked.values())]);
    for (const [place, objectId] of asked) {
        if (lastCalls.get(place) !== call) continue;
        if (objectOf(place) === objectId && shown.has(objectId)) writeSymbol(place, symbol);
        else removeSymbol(place);
    }
}
