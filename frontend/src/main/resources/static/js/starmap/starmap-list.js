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
import { filterStep } from '/js/starmap/starmap-filter-actions.js';
import { filterNote } from '/js/starmap/starmap-filter-note.js';
import { offersHeading, renderOffers } from '/js/starmap/starmap-good-list.js';
import { symbolOf } from '/js/starmap/starmap-kinds.js';
import { isPlace } from '/js/starmap/starmap-model.js';
import { placeGroups } from '/js/starmap/starmap-place-groups.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { objectRow, rowItem, systemRow } from '/js/starmap/starmap-rows.js';
import { hitsInWords, renderHits } from '/js/starmap/starmap-search-list.js';
import { countText, mapText } from '/js/starmap/starmap-text.js';
import { applyTones } from '/js/starmap/starmap-tones.js';

/** @import { OffersState } from '/js/starmap/starmap-good-list.js' */
/** @import { SearchState } from '/js/starmap/starmap-search-list.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { LayerView } from '/js/starmap/starmap-layers.js' */
/** @import { RowSigns } from '/js/starmap/starmap-signs.js' */
/** @import { LoadState } from '/js/starmap/starmap-loader.js' */
/** @import { ListRow } from '/js/starmap/starmap-rows.js' */

/**
 * What the list shows.
 *
 * @typedef {object} ListState
 * @property {StarmapModel} model the loaded objects
 * @property {string | null} focus the level on screen, or null for the overview
 * @property {string | null} selected the chosen object
 * @property {LoadState} loading the loading state of the focused system, or of the overview
 * @property {(object: MapObject) => boolean} [visible] whether a member of the level is on screen
 * @property {boolean} [grouped] whether it shows the places of an opened group alone
 * @property {Set<string>} [behind] the objects on the far side of the globe
 * @property {SearchState | null} [search] the search, whose hits replace the places
 * @property {OffersState | null} [offers] the good of the filter, whose places replace the level
 * @property {boolean} [filtering] whether the good or the stock of the filter is being read
 * @property {LayerView['lists']} [lists] the lists of the layers, shown above the places
 * @property {RowSigns} [signs] the stock signs of the layers
 */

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
                    return rowItem({ id, symbol, name, sub: detail, body: object?.body }, selected);
                },
            )}</ul>`,
    )}`;
}

/**
 * Renders the star systems.
 *
 * @param {ListState} state what the list shows
 * @returns {KrtHtml} the list
 */
function systemList({ model, signs }) {
    return krtHtml`<h3 class="place-list__title">${mapText('systems')}</h3><ul class="place-list">${[
        ...model.systems.values(),
    ].map((system) =>
        rowItem({ ...systemRow(model, system.id), signs: signs?.get(system.id) }, null),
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
        if (nothingMatches(state.model, focus)) return krtHtml``;
        return krtHtml`<p class="empty-state">${mapText('empty')}</p>`;
    }
    return krtHtml`${groups.map((group) => {
        const rows = group.body ? [group.body, ...group.rows] : group.rows;
        return krtHtml`<h3 class="place-list__title">${
            group.body ? group.body.name : mapText('free')
        }</h3><ul class="place-list">${rows.map((object) => {
            const row = objectRow(state, object);
            return rowItem(object.id === focus ? aboutRow(row) : row, state.selected);
        })}</ul>`;
    })}`;
}

/**
 * Turns the row of the level on screen into the one that opens its details.
 *
 * @param {ListRow} row the row of the level
 * @returns {ListRow} the row „Über …"
 */
function aboutRow(row) {
    return { ...row, name: mapText('area.about', row.name) };
}

/**
 * Renders the row that opens the details of the star system on screen.
 *
 * @param {ListState} state what the list shows
 * @returns {KrtHtml} the list, empty for another level and for a group
 */
function aboutSystem({ model, focus, selected, grouped }) {
    if (focus === null || grouped || !model.systems.has(focus)) return krtHtml``;
    return krtHtml`<ul class="place-list">${rowItem(aboutRow(systemRow(model, focus)), selected)}</ul>`;
}

/**
 * Whether the filters leave nothing of a level.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string | null} focus the level on screen, or null for the overview
 * @returns {boolean} true when a filter is set and no place there matches
 */
function nothingMatches(model, focus) {
    return model.filter.narrows && focus !== null && model.placesOn(focus) === 0;
}

/**
 * Says what the filters leave out: that nothing on the level matches, and how many matches are of a
 * kind that is off.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {string | null} focus the level on screen, or null for the overview
 * @returns {KrtHtml} the notes
 */
function filterNotes(model, focus) {
    const hidden = model.hiddenMatches();
    const kinds = [...new Set(hidden.map(({ kind }) => kind))];
    return krtHtml`${nothingMatches(model, focus) ? krtHtml`<p class="empty-state">${mapText('filter.none')}</p>` : ''}${
        hidden.length === 0
            ? ''
            : filterNote(
                  countText('filter.offKind', 'filter.offKinds', hidden.length),
                  mapText('filter.showKinds'),
                  filterStep('show', ...kinds),
              )
    }`;
}

/**
 * Describes what the list shows, for its heading and the grip of the sheet.
 *
 * @param {ListState} state what the list shows
 * @returns {string} the number of hits or of the places of a good, else the level
 */
export function listHeading(state) {
    if (state.search) return hitsInWords(state.search.hits.length);
    return state.offers ? offersHeading(state.offers, state.model) : levelHeading(state);
}

/**
 * Describes the level on screen.
 *
 * @param {Pick<ListState, 'model' | 'focus'>} state the loaded objects and the level
 * @returns {string} the level's name with the number of its places
 */
export function levelHeading(state) {
    const level = state.model.pathTo(state.focus).at(-1);
    if (state.focus === null || !level) return mapText('overview');
    const object = state.model.objects.get(state.focus);
    const places = object ? state.model.placesOn(object.id) : state.model.placesIn(state.focus);
    if (places === null) return level.name;
    return `${level.name} · ${places === 1 ? mapText('place') : mapText('places', places)}`;
}

/**
 * Renders the list. While the level's system is missing it says so instead of being empty.
 *
 * @param {HTMLElement} target the list's body
 * @param {ListState} state what the list shows
 */
export function renderPlaceList(target, state) {
    if (state.search) {
        target.setAttribute('aria-busy', String(state.search.loading.length > 0));
        if (updateRegion(target, renderHits(state.search, state))) applyTones(target);
        return;
    }
    if (state.offers) {
        const busy = state.filtering || state.offers.loading.length > 0;
        target.setAttribute('aria-busy', String(busy));
        const notes = filterNotes(state.model, null);
        const markup = krtHtml`${notes}${renderOffers(state.offers, state)}`;
        if (updateRegion(target, markup)) applyTones(target);
        return;
    }
    const { model, focus, loading, filtering } = state;
    const settled = loading === 'ready' || loading === 'failed';
    target.setAttribute('aria-busy', String(filtering || !settled));
    if (loading !== 'ready') {
        const name = focus === null ? null : model.pathTo(focus).at(-1)?.name;
        updateRegion(target, missingNote(name ?? null, loading === 'failed'));
        return;
    }
    const places = focus === null ? systemList(state) : placeLists(state, focus);
    const markup = krtHtml`${layerLists(state)}${aboutSystem(state)}${filterNotes(model, focus)}${places}`;
    if (!updateRegion(target, markup)) return;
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
