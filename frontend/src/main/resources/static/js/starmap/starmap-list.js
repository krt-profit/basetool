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
 * Renders the place list of the starmap (REQ-MAP-025): the systems on the overview, below it the
 * places grouped by celestial body. Every row is a button, so the list does by keyboard what the
 * map does by pointer.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { symbolOf } from '/js/starmap/starmap-kinds.js';
import { isEnterable, isPlace } from '/js/starmap/starmap-model.js';
import { placeGroups } from '/js/starmap/starmap-place-groups.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { applyTones } from '/js/starmap/starmap-tones.js';

/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { LoadState } from '/js/starmap/starmap-loader.js' */

/**
 * What the list shows.
 *
 * @typedef {object} ListState
 * @property {StarmapModel} model the loaded objects
 * @property {string | null} focus the level on screen, or null for the overview
 * @property {string | null} selected the chosen object
 * @property {LoadState} loading the loading state of the focused system, or of the overview
 * @property {(object: MapObject) => boolean} [visible] whether a member of the level is on screen
 * @property {Set<string>} [behind] the objects on the far side of the globe
 * @property {LayerView['lists']} [lists] the lists of the layers, shown above the places
 */

/**
 * One row of the list.
 *
 * @typedef {object} ListRow
 * @property {string} id the system or object it opens
 * @property {string} symbol the sprite symbol after `krt-map-`
 * @property {string} name the name
 * @property {string} sub the line below the name
 * @property {string | null} [tone] the planet tone of a body
 * @property {boolean} [body] whether it is a star, planet or moon
 * @property {number} [count] how many places it holds
 */

/**
 * Renders a symbol.
 *
 * @param {ListRow} row the row
 * @returns {KrtHtml} the symbol
 */
function rowSymbol(row) {
    const classes = row.body ? 'map-symbol map-body' : 'map-symbol';
    return krtHtml`<svg class="${classes}" aria-hidden="true"${
        row.tone ? krtHtml` data-map-tone="${row.tone}"` : ''
    }><use href="#krt-map-${row.symbol}"></use></svg>`;
}

/**
 * Renders a row.
 *
 * @param {ListRow} row the row
 * @param {string | null} selected the chosen object
 * @returns {KrtHtml} the list item
 */
function rowItem(row, selected) {
    const chosen = row.id === selected;
    return krtHtml`<li><button type="button" class="master-row${
        chosen ? ' is-active' : ''
    }" data-map-id="${row.id}"${
        chosen ? krtHtml` aria-current="true"` : ''
    }>${rowSymbol(row)}<span class="place-list__main">${row.name}<span class="place-list__sub">${
        row.sub
    }</span></span>${
        row.count === undefined ? '' : krtHtml`<span class="place-list__value">${row.count}</span>`
    }</button></li>`;
}

/**
 * Describes a map object as a row.
 *
 * @param {ListState} state what the list shows
 * @param {MapObject} object the object
 * @returns {ListRow} the row
 */
function objectRow({ model, behind }, object) {
    const kind = isPlace(object) ? mapText(`kind.${object.kind}`) : mapText(`body.${object.body}`);
    return {
        id: object.id,
        symbol: isPlace(object) ? symbolOf(object.kind) : 'body',
        name: object.name,
        sub: [
            kind,
            ...(object.mark ? [mapText(`mark.${object.mark}`)] : []),
            ...(behind?.has(object.id) ? [mapText('behind')] : []),
        ].join(' · '),
        tone: object.tone,
        body: !isPlace(object),
        count: isEnterable(object) ? model.placesOn(object.id) : undefined,
    };
}

/**
 * Renders the lists of the layers.
 *
 * @param {ListState} state what the list shows
 * @returns {KrtHtml} the lists
 */
function layerLists({ model, selected, lists = [] }) {
    return krtHtml`${lists.map(
        ({ title, rows }) =>
            krtHtml`<h3 class="place-list__title">${title}</h3><ul class="place-list">${rows.map(
                ({ id, name, detail }) => {
                    const object = model.objects.get(id);
                    const symbol = object && isPlace(object) ? symbolOf(object.kind) : 'body';
                    const body = object !== undefined && !isPlace(object);
                    return rowItem({ id, symbol, name, sub: detail, body }, selected);
                },
            )}</ul>`,
    )}`;
}

/**
 * Renders the star systems.
 *
 * @param {StarmapModel} model the loaded objects
 * @returns {KrtHtml} the list
 */
function systemList(model) {
    return krtHtml`<h3 class="place-list__title">${mapText('systems')}</h3><ul class="place-list">${[
        ...model.systems.values(),
    ].map((system) =>
        rowItem(
            {
                id: system.id,
                symbol: 'system',
                name: system.name,
                sub: mapText('body.SYSTEM'),
                count: system.places,
            },
            null,
        ),
    )}</ul>`;
}

/**
 * Renders the places of a level by celestial body.
 *
 * @param {ListState} state what the list shows
 * @param {string} focus the level on screen
 * @returns {KrtHtml} the groups, or a line that says nothing lies there
 */
function placeLists(state, focus) {
    const groups = placeGroups(state.model, focus, state.visible);
    if (groups.length === 0) {
        return krtHtml`<p class="empty-state">${mapText('empty')}</p>`;
    }
    return krtHtml`${groups.map((group) => {
        const rows = group.body ? [group.body, ...group.rows] : group.rows;
        return krtHtml`<h3 class="place-list__title">${
            group.body ? group.body.name : mapText('free')
        }</h3><ul class="place-list">${rows.map((object) =>
            rowItem(objectRow(state, object), state.selected),
        )}</ul>`;
    })}`;
}

/**
 * Describes the level the list shows, for its heading and the grip of the sheet.
 *
 * @param {ListState} state what the list shows
 * @returns {string} the level's name with the number of its places
 */
export function listHeading(state) {
    const level = state.model.pathTo(state.focus).at(-1);
    if (state.focus === null || !level) return mapText('overview');
    const object = state.model.objects.get(state.focus);
    const system = state.model.systems.get(state.focus);
    const places = object ? state.model.placesOn(object.id) : (system?.places ?? 0);
    return `${level.name} · ${places === 1 ? mapText('place') : mapText('places', places)}`;
}

/**
 * Renders the list. While the level's system is missing it says so instead of being empty.
 *
 * @param {HTMLElement} target the list's body
 * @param {ListState} state what the list shows
 */
export function renderPlaceList(target, state) {
    const { model, focus, loading } = state;
    target.setAttribute('aria-busy', String(loading !== 'ready' && loading !== 'failed'));
    if (loading !== 'ready') {
        const name = focus === null ? null : model.pathTo(focus).at(-1)?.name;
        updateRegion(target, missingNote(name ?? null, loading === 'failed'));
        return;
    }
    const places = focus === null ? systemList(model) : placeLists(state, focus);
    if (!updateRegion(target, krtHtml`${layerLists(state)}${places}`)) return;
    applyTones(target);
}

/**
 * Says that a system, or the whole map, is not there yet or failed to load.
 *
 * @param {string | null} name the system, or null for the whole map
 * @param {boolean} failed whether loading failed
 * @returns {KrtHtml} the line
 */
function missingNote(name, failed) {
    if (failed) return krtHtml`<p class="empty-state">${missingText(name, true)}</p>`;
    return krtHtml`<p class="empty-state"><span class="krt-spinner" aria-hidden="true"></span> ${missingText(
        name,
        false,
    )}</p>`;
}

/**
 * The sentence for a system, or the whole map, that is not there yet or failed to load.
 *
 * @param {string | null} name the system, or null for the whole map
 * @param {boolean} failed whether loading failed
 * @returns {string} the sentence
 */
export function missingText(name, failed) {
    if (name === null) return mapText(failed ? 'failedAll' : 'loadingAll');
    return mapText(failed ? 'failed' : 'loading', name);
}
