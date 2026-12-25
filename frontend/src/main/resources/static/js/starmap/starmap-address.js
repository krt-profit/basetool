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
 * The address of the page (REQ-MAP-033): the object on screen, its open tab and the filters. View,
 * zoom, search text and everything about stock stay out of it.
 */

import { ALL_EQUIPMENT } from '/js/starmap/starmap-equipment.js';
import { ALL_KINDS } from '/js/starmap/starmap-kinds.js';

/** @import { FilterChoices } from '/js/starmap/starmap-filter.js' */
/** @import { Good } from '/js/starmap/starmap-good.js' */

/**
 * What an address says.
 *
 * @typedef {object} MapAddress
 * @property {string | null} object the star system, body or place, or null for the overview
 * @property {string | null} tab the open tab, or null when it names none
 * @property {FilterChoices | null} choices the switched kinds and the wanted equipment, or null when
 *     the address names no filter at all
 * @property {Good | null} good the commodity or item
 */

/**
 * An address as the page writes it.
 *
 * @typedef {MapAddress & { added: Record<string, string> }} WrittenAddress `added` is what the
 *     extensions of the page keep in it
 */

/**
 * Reads the commodity or item of an address.
 *
 * @param {URLSearchParams} params the query
 * @returns {Good | null} the good, or null without one
 */
function goodOf(params) {
    const [commodity, item] = [params.get('commodity'), params.get('item')];
    if (commodity) {
        const side = params.get('side') === 'SELL' ? 'SELL' : 'BUY';
        return { type: 'commodity', id: commodity, side };
    }
    return item ? { type: 'item', id: item, side: 'BUY' } : null;
}

/**
 * Reads an address. Kinds and equipment the map does not know are left out.
 *
 * @param {string} query the query string
 * @returns {MapAddress} what it says
 */
export function readAddress(query) {
    const params = new URLSearchParams(query);
    const named = (/** @type {string} */ name, /** @type {string[]} */ known) => {
        const values = (params.get(name) ?? '').split(',');
        return known.filter((value) => values.includes(value));
    };
    const kinds = Object.fromEntries([
        ...named('show', ALL_KINDS).map((kind) => [kind, true]),
        ...named('hide', ALL_KINDS).map((kind) => [kind, false]),
    ]);
    const equipment = named('equipment', ALL_EQUIPMENT);
    const good = goodOf(params);
    const filters = good !== null || equipment.length > 0 || Object.keys(kinds).length > 0;
    return {
        object: params.get('object') || null,
        tab: params.get('tab') || null,
        choices: filters ? { kinds, equipment } : null,
        good,
    };
}

/**
 * Writes an address.
 *
 * @param {WrittenAddress} address what it says
 * @returns {string} the query string with its question mark, or an empty one
 */
export function writeAddress({ object, tab, choices, good, added }) {
    const { kinds = {}, equipment = [] } = choices ?? {};
    const switched = (/** @type {boolean} */ on) =>
        ALL_KINDS.filter((kind) => kinds[kind] === on).join(',');
    const sells = good?.type === 'commodity' && good.side === 'SELL';
    const params = Object.entries({
        object,
        tab,
        show: switched(true),
        hide: switched(false),
        equipment: equipment.join(','),
        ...(good === null ? {} : { [good.type]: good.id }),
        side: sells ? 'SELL' : null,
        ...added,
    }).flatMap(([name, value]) => (value ? [[name, value]] : []));
    return params.length === 0 ? '' : `?${new URLSearchParams(params)}`;
}
