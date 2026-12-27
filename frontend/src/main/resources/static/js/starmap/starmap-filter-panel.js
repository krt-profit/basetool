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

/** The filter panel of the map with its button and the chips beside it (REQ-MAP-023). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { countTile } from '/js/starmap/starmap-count-tile.js';
import { ALL_EQUIPMENT } from '/js/starmap/starmap-equipment.js';
import { filterStep } from '/js/starmap/starmap-filter-actions.js';
import { goodText } from '/js/starmap/starmap-good.js';
import { ALL_KINDS, BODY_KIND } from '/js/starmap/starmap-kinds.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapFilter } from '/js/starmap/starmap-filter.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * A filter that is set.
 *
 * @typedef {object} FilterChip
 * @property {string} text its name
 * @property {string} step the step that takes it away
 */

/**
 * Names the switched kinds. The celestial bodies stay with every choice, so they do not count as the
 * only kind.
 *
 * @param {MapFilter} filter the filters
 * @returns {string} such as „Nur Stationen" or „5 von 9 Arten"
 */
function kindsInWords(filter) {
    const on = ALL_KINDS.filter((kind) => filter.isOn(kind));
    const places = on.filter((kind) => kind !== BODY_KIND);
    return places.length === 1
        ? mapText('filter.only', mapText(`kinds.${places[0]}`))
        : mapText('filter.kinds', on.length);
}

/**
 * Lists the filters that are set.
 *
 * @param {MapFilter} filter the filters
 * @returns {FilterChip[]} the chips in the order of the panel
 */
export function chipsOf(filter) {
    return [
        ...(filter.good ? [{ text: goodText(filter.good), step: filterStep('good') }] : []),
        ...ALL_EQUIPMENT.filter((part) => filter.equipment.has(part)).map((part) => ({
            text: mapText(`equipment.${part}`),
            step: filterStep('equipment', part),
        })),
        ...(filter.source
            ? [
                  {
                      text: mapText('filter.source', mapText(`stock.${filter.source.section}`)),
                      step: filterStep('source'),
                  },
              ]
            : []),
        ...(filter.withStock
            ? [{ text: mapText('filter.withStock'), step: filterStep('stock') }]
            : []),
        ...(filter.kinds.size > 0
            ? [{ text: kindsInWords(filter), step: filterStep('kinds') }]
            : []),
    ];
}

/**
 * Renders the chips. From two on, one button takes them all away.
 *
 * @param {FilterChip[]} chips the filters that are set
 * @param {Set<string>} added the names of those that were just set
 * @returns {KrtHtml} the chips
 */
function chipRow(chips, added) {
    return krtHtml`${chips.map(({ text, step }) => {
        const remove = mapText('filter.remove', text);
        return krtHtml`<span class="filter-chip${added.has(text) ? ' is-added' : ''}"><span class="filter-chip__text" title="${text}">${text}</span> <button type="button" class="filter-chip__remove" data-map-filter="${step}" aria-label="${remove}" title="${remove}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-close"></use></svg></button></span>`;
    })}${
        chips.length > 1
            ? krtHtml`<button type="button" class="filter-chips__reset" data-map-filter="${filterStep('reset')}">${mapText('filter.resetAll')}</button>`
            : ''
    }`;
}

/**
 * Prepares who takes the focus when the chip that has it is taken away: the chip that moves up to its
 * place, else the last one, else the filter button. The reset hands it to the filter button.
 *
 * @param {HTMLElement} row the row of the chips before the change
 * @param {HTMLElement} button the filter button
 * @returns {() => HTMLElement} names the heir after the change
 */
function chipHeir(row, button) {
    const removes = () =>
        /** @type {HTMLElement[]} */ ([...row.querySelectorAll('.filter-chip__remove')]);
    const at = removes().findIndex((remove) => remove === document.activeElement);
    return () => {
        const left = removes();
        return left[Math.min(at, left.length - 1)] ?? button;
    };
}

/**
 * Counts objects.
 *
 * @param {MapObject[]} objects the objects
 * @param {(object: MapObject) => boolean} accept which ones to count
 * @returns {number} how many
 */
const countOf = (objects, accept) => objects.filter(accept).length;

/**
 * Renders button, chips and panel. The counts are those of the star system on screen, or of all,
 * whatever the filters are.
 *
 * @param {{ menu: HTMLElement, chips: HTMLElement }} parts the filter's menu and the row of its chips
 * @param {MapFilter} filter the filters
 * @param {StarmapModel} model the loaded objects
 * @param {string | null} system the star system on screen, or null for the overview
 * @param {string[]} stockLayers the layers with stock that are on
 * @param {Set<string>} added the names of the filters that were just set
 */
export function renderFilter({ menu, chips: row }, filter, model, system, stockLayers, added) {
    const find = (/** @type {string} */ selector) =>
        /** @type {HTMLElement} */ (menu.querySelector(selector));
    const chips = chipsOf(filter);
    const button = find('[aria-controls]');
    button.classList.toggle('is-filtered', chips.length > 0);
    button.setAttribute(
        'aria-label',
        chips.length > 0 ? mapText('filter.active', chips.length) : mapText('filter'),
    );
    const badge = find('[data-map-filter-count]');
    badge.hidden = chips.length === 0;
    badge.textContent = String(chips.length);
    updateRegion(row, chipRow(chips, added), { nameHeir: chipHeir(row, button) });
    row.hidden = chips.length === 0;
    for (const input of /** @type {NodeListOf<HTMLInputElement>} */ (
        menu.querySelectorAll('[data-map-layer]')
    )) {
        input.checked = stockLayers.includes(input.dataset.mapLayer ?? '');
    }
    const withStock = /** @type {HTMLInputElement} */ (find('[data-map-with-stock]'));
    withStock.checked = filter.withStock;
    withStock.disabled = stockLayers.length === 0;
    find('[data-map-stock-hint]').hidden = stockLayers.length > 0;

    const loaded = [...model.objects.values()];
    const here = system === null ? loaded : loaded.filter(({ systemId }) => systemId === system);
    const offered = ALL_EQUIPMENT.filter(
        (part) => filter.equipment.has(part) || loaded.some(({ equipment }) => equipment.has(part)),
    );
    updateRegion(
        find('[data-map-equipment]'),
        krtHtml`${offered.map((part) =>
            countTile({
                name: mapText(`equipment.${part}`),
                step: filterStep('equipment', part),
                on: filter.equipment.has(part),
                count: countOf(here, ({ equipment }) => equipment.has(part)),
            }),
        )}`,
    );
    updateRegion(
        find('[data-map-kinds]'),
        krtHtml`${ALL_KINDS.map((kind) =>
            countTile({
                name: mapText(`kinds.${kind}`),
                step: filterStep('kind', kind),
                on: filter.isOn(kind),
                count: countOf(here, (object) => object.kind === kind),
            }),
        )}`,
    );
}
