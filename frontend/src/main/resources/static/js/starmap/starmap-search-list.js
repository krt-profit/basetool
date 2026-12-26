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

/** Renders the hits of the starmap's search in place of the place list (REQ-MAP-022). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { filterStep } from '/js/starmap/starmap-filter-actions.js';
import { filterNote } from '/js/starmap/starmap-filter-note.js';
import { objectRow, pathOf, rowItem } from '/js/starmap/starmap-rows.js';
import { countText, mapText } from '/js/starmap/starmap-text.js';

/** @import { RowState } from '/js/starmap/starmap-rows.js' */
/** @import { SearchHit } from '/js/starmap/starmap-search.js' */

/**
 * The star systems that are missing in a list of all systems.
 *
 * @typedef {object} Pending
 * @property {string[]} loading the names of the systems that are still to come
 * @property {string[]} failed the names of the systems that failed to load
 */

/**
 * What a search found besides the missing systems.
 *
 * @typedef {object} Found
 * @property {SearchHit[]} hits the hits, those in the area on screen first
 * @property {number} [outside] how many hits the filters leave out
 * @property {string | null} area the name of the area that was on screen, or null for the overview
 */

/** @typedef {Found & Pending} SearchState */

/**
 * Renders the systems a list of all systems could not cover.
 *
 * @param {Pending} pending the systems
 * @returns {KrtHtml} one line per system
 */
export function pendingNotes({ loading, failed }) {
    return krtHtml`${loading.map(
        (name) => krtHtml`<p class="empty-state">${mapText('loading', name)}</p>`,
    )}${failed.map((name) => krtHtml`<p class="empty-state">${mapText('failed', name)}</p>`)}`;
}

/**
 * Counts hits in words.
 *
 * @param {number} count how many hits
 * @returns {string} the text
 */
export function hitsInWords(count) {
    return countText('hit', 'hits', count);
}

/**
 * Renders a hit: what it is, where it lies, and which terminal or shop was found.
 *
 * @param {SearchHit} hit the hit
 * @param {RowState} state the loaded objects and the chosen one
 * @returns {KrtHtml} the row
 */
function hitRow({ object, by }, state) {
    const row = objectRow(state, object);
    const sub = [
        ...(by ? [mapText(`by.${by.part}`, by.name)] : []),
        row.sub,
        ...pathOf(state.model, object),
    ].join(' · ');
    return rowItem({ ...row, sub, count: undefined }, state.selected);
}

/**
 * Renders what a search found and what it could not search. „No hits" stands only when every system
 * was searched.
 *
 * @param {SearchState} search what was found
 * @param {RowState} state the loaded objects and the chosen one
 * @returns {KrtHtml} the list
 */
export function renderHits({ hits, outside = 0, area, loading, failed }, state) {
    const groups = [
        { title: area ?? '', rows: hits.filter(({ here }) => here) },
        {
            title: area === null ? mapText('found') : mapText('elsewhere'),
            rows: hits.filter(({ here }) => !here),
        },
    ].filter(({ rows }) => rows.length > 0);
    const complete = loading.length === 0 && failed.length === 0;
    return krtHtml`${pendingNotes({ loading, failed })}${
        hits.length === 0 && complete
            ? krtHtml`<p class="empty-state">${mapText('noHits')}</p>`
            : ''
    }${
        outside === 0
            ? ''
            : filterNote(
                  countText('filter.outsideOne', 'filter.outside', outside),
                  mapText('filter.clear'),
                  filterStep('clear'),
              )
    }${groups.map(
        ({ title, rows }) =>
            krtHtml`<h3 class="place-list__title">${title}</h3><ul class="place-list">${rows.map(
                (hit) => hitRow(hit, state),
            )}</ul>`,
    )}`;
}
