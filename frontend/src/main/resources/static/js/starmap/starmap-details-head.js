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

/** Renders the head of the details of a place, body or system (REQ-MAP-015, REQ-MAP-019). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { isMeasurable } from '/js/starmap/starmap-measurement.js';
import { objectRow, pathOf, rowSymbol } from '/js/starmap/starmap-rows.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */
/** @import { ListRow } from '/js/starmap/starmap-rows.js' */

/** The id of the place's name, which labels the panel. */
export const DETAILS_TITLE = 'starmap-details-title';

/** The icon of measuring. */
const RULER = krtHtml`<svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-ruler"></use></svg>`;

/**
 * What the head says.
 *
 * @typedef {object} HeadFacts
 * @property {ListRow} row the symbol
 * @property {string} name the name
 * @property {string[]} facts what stands below the name
 * @property {string[]} [chips] what stands below both
 * @property {string | null} [from] the object to measure from, or null when it cannot be measured
 */

/**
 * Renders a head with the button that closes the details.
 *
 * @param {HeadFacts} head what it says
 * @returns {KrtHtml} the head
 */
export function detailsHead({ row, name, facts, chips = [], from = null }) {
    const close = mapText('details.close');
    const measure = mapText('measure.from');
    return krtHtml`<div class="place-head__top">${rowSymbol(
        row,
    )}<div class="place-head__name"><h2 class="place-head__title" id="${DETAILS_TITLE}" tabindex="-1" data-details-title>${name}</h2><p class="place-head__meta">${facts.join(
        ' · ',
    )}</p></div>${
        from === null
            ? ''
            : krtHtml`<button type="button" class="btn btn-ghost btn-icon place-head__measure" data-details-measure="${from}" aria-label="${measure}" title="${measure}">${RULER}</button>`
    }<button type="button" class="btn btn-ghost btn-icon" data-details-close aria-label="${close}" title="${close}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-close"></use></svg></button></div>${
        chips.length === 0
            ? ''
            : krtHtml`<div class="chip-line">${chips.map(
                  (chip) => krtHtml`<span class="chip chip--data">${chip}</span>`,
              )}</div>`
    }${
        from === null
            ? ''
            : krtHtml`<div class="place-head__actions"><button type="button" class="btn btn-ghost" data-details-measure="${from}">${RULER} <span>${measure}</span></button></div>`
    }`;
}

/**
 * Renders the head of a place: name, kind and location come from the map, the rest once it is read.
 *
 * @param {StarmapModel} model the loaded objects
 * @param {MapObject} object the place
 * @param {ApiDto<'StarmapPlaceDto'> | null} place what was read about it, or null before that
 * @returns {KrtHtml} the head
 */
export function renderHead(model, object, place) {
    const row = objectRow({ model, selected: null }, object);
    const chips = place
        ? [
              place.armistice ? mapText('armistice') : null,
              place.monitored ? mapText('monitored') : null,
              localisedName(place.jurisdiction, place.jurisdictionDe),
              place.faction,
          ].flatMap((chip) => chip || [])
        : [];
    return detailsHead({
        row,
        name: object.name,
        facts: [row.sub, ...pathOf(model, object)],
        chips,
        from: isMeasurable(object) ? object.id : null,
    });
}
