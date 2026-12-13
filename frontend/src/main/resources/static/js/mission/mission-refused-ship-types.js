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

import { localisedName } from '/js/kernel/krt-localised-name.js';

/** @typedef {ApiDto<'ShipTypeDto'>} ShipType */
/** @typedef {ApiDto<'MissionTemplateDto'>} MissionTemplate */

/**
 * A unit row of the create draft: the template's unit, with the hint naming the type it left out.
 *
 * @typedef {Omit<ApiDto<'MissionTemplateUnit'>, 'shipTypeId'>
 *     & { shipTypeId?: string | null, refusedShipType?: string }} DraftUnit
 */

/**
 * The states of a ship type missions refuse that a chip names, each with its test, in the order a
 * unit shows the first that applies; the mission views show the same order. A concept ship's chip,
 * which names RSI's stage when the pledge dataset gives one, stands in place of „Nicht im Spiel"
 * (REQ-P4K-080, REQ-P4K-086).
 */
const REFUSALS = /** @type {const} */ ([
    ['noLongerInGame', (/** @type {ShipType} */ type) => type.noLongerInGame === true],
    ['conceptShip', (/** @type {ShipType} */ type) => type.typeStatus === 'CONCEPT_SHIP'],
    ['inConcept', (/** @type {ShipType} */ type) => type.typeStatus === 'IN_CONCEPT'],
    ['inProduction', (/** @type {ShipType} */ type) => type.typeStatus === 'IN_PRODUCTION'],
    ['notInGame', (/** @type {ShipType} */ type) => type.notInGame === true],
    ['hidden', (/** @type {ShipType} */ type) => type.hidden === true],
]);

/** @typedef {typeof REFUSALS[number][0]} Refusal */

/**
 * Names the state a refused ship type's chip shows.
 *
 * @param {ShipType} shipType a ship type missions refuse
 * @returns {Refusal | null} the first state that applies, or null when none of them does
 */
export function refusalOf(shipType) {
    return REFUSALS.find(([, applies]) => applies(shipType))?.[0] ?? null;
}

/**
 * Labels a refused ship type for the template editor's ship-type field.
 *
 * @param {ShipType} shipType a ship type missions refuse
 * @param {Record<Refusal, string>} chips the localized chip text of each state
 * @returns {{ name: string, chip: string }} the shown name and the chip text, empty for none
 */
export function refusedShipTypeLabel(shipType, chips) {
    const refusal = refusalOf(shipType);
    return {
        name: localisedName(shipType.name, shipType.nameDe),
        chip: refusal ? chips[refusal] : '',
    };
}

/**
 * Indexes the ship types a template's units name that missions refuse.
 *
 * @param {ShipType[] | undefined} shipTypes the template's refused ship types, absent for a draft
 * @returns {Map<string, ShipType>} the types by id
 */
export function indexRefusedShipTypes(shipTypes) {
    return new Map((shipTypes || []).flatMap((type) => (type.id ? [[type.id, type]] : [])));
}

/**
 * Turns a unit plan into create-draft rows (REQ-MISSION-036, REQ-MISSION-037). A unit of a type
 * missions refuse enters without the type, keeping its name, note, flag and frequency, and carries
 * the hint naming the type; a mission or template create refuses such a type.
 *
 * @param {Pick<MissionTemplate, 'units' | 'refusedShipTypes'>} template the units and the types
 *     among theirs that missions refuse
 * @param {string} hint the localized hint, `{0}` standing for the type's name
 * @returns {DraftUnit[]} the draft rows in unit order
 */
export function draftUnits(template, hint) {
    const refused = indexRefusedShipTypes(template.refusedShipTypes);
    return (template.units || []).map((unit) => {
        const type = unit.shipTypeId ? refused.get(unit.shipTypeId) : undefined;
        if (!type) return unit;
        const name = localisedName(type.name, type.nameDe);
        return { ...unit, shipTypeId: null, refusedShipType: hint.replace('{0}', () => name) };
    });
}
