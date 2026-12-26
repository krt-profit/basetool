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
 * The tab *Überblick* of the place details (REQ-MAP-015, REQ-MAP-016): the equipment with who states
 * it, the yields of the refinery and the game's description.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedLang, localisedName } from '/js/kernel/krt-localised-name.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { DetailsTab } from '/js/starmap/starmap-details.js' */

/** @typedef {ApiDto<'StarmapPlaceDto'>} PlaceAnswer */

/**
 * Lists the equipment with the text of who states it.
 *
 * @param {PlaceAnswer} place what was read
 * @returns {{ name: string, origin: string }[]} the equipment
 */
function equipmentOf({ equipment = [], furtherAmenities = [] }) {
    return [
        ...equipment.map((part) => ({
            name: mapText(`equipment.${part.equipment}`),
            origin: mapText(`origin.${part.origin}`),
        })),
        ...furtherAmenities.map((name) => ({ name, origin: mapText('origin.GAME') })),
    ];
}

/**
 * Renders the equipment. Who states a part stands in its tooltip and, for a member without a
 * pointer, in the list below that opens.
 *
 * @param {{ name: string, origin: string }[]} parts the equipment
 * @returns {KrtHtml} the section
 */
function equipmentSection(parts) {
    return krtHtml`<h3 class="place-list__title">${mapText('equipment')}</h3><div class="place-facts"><div class="chip-line">${parts.map(
        ({ name, origin }) =>
            krtHtml`<span class="chip chip--data" title="${origin}">${name}</span>`,
    )}</div><details class="place-facts__origins"><summary>${mapText(
        'origins',
    )}</summary><div class="kv-compact">${parts.map(
        ({ name, origin }) =>
            krtHtml`<span class="kv-key">${name}</span><span class="kv-val">${origin}</span>`,
    )}</div></details></div>`;
}

/**
 * Writes a yield bonus with its sign.
 *
 * @param {number} percent the bonus
 * @returns {string} the text
 */
function signed(percent) {
    return `${percent > 0 ? '+' : ''}${percent} %`;
}

/**
 * Renders the yields of the refinery, each with its averages.
 *
 * @param {ApiDto<'MapRefineryYield'>[]} yields the yields
 * @returns {KrtHtml} the section
 */
function yieldSection(yields) {
    return krtHtml`<h3 class="place-list__title">${mapText('yields')}</h3><ul class="place-list">${yields.map(
        (row) => {
            const averages = [
                row.weekAveragePercent == null
                    ? null
                    : mapText('yields.week', signed(row.weekAveragePercent)),
                row.monthAveragePercent == null
                    ? null
                    : mapText('yields.month', signed(row.monthAveragePercent)),
            ].filter(Boolean);
            return krtHtml`<li><a class="master-row" href="/materials/${row.materialId}"><span class="place-list__main">${localisedName(
                row.name,
                row.nameDe,
            )}</span><span class="place-list__value">${signed(row.percent ?? 0)}${
                averages.length === 0
                    ? ''
                    : krtHtml`<span class="place-list__sub">${averages.join(' · ')}</span>`
            }</span></a></li>`;
        },
    )}</ul>`;
}

/** @type {DetailsTab} */
export const overviewTab = {
    id: 'overview',
    atOnce: true,
    outOfGame: false,
    count: () => null,
    read: (id) => krtFetch.getJson(`/starmap/places?id=${encodeURIComponent(id)}`),
    render: (object, /** @type {PlaceAnswer} */ place) => {
        const parts = equipmentOf(place);
        const yields = place.refineryYields ?? [];
        const description = localisedName(place.description, place.descriptionDe);
        return krtHtml`${parts.length > 0 ? equipmentSection(parts) : ''}${
            yields.length > 0 ? yieldSection(yields) : ''
        }${object.linked ? '' : krtHtml`<p class="empty-state">${mapText('unlinked')}</p>`}${
            description
                ? krtHtml`<h3 class="place-list__title">${mapText('description')}</h3><p class="place-facts place-facts__text" lang="${localisedLang(
                      place.descriptionDe,
                  )}">${description}</p>`
                : ''
        }`;
    },
};
