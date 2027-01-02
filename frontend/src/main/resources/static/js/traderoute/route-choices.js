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

/** Finds what a route request can name by its id (REQ-TRADE-072). */

import { localisedName } from '/js/kernel/krt-localised-name.js';

/** @typedef {ApiDto<'RouteChoicesResponse'>} ChoicesDto */
/** @typedef {ApiDto<'ShipChoicesResponse'>} ShipsDto */
/** @typedef {ApiDto<'TerminalChoice'>} TerminalChoice */
/** @typedef {ApiDto<'CommodityChoice'>} CommodityChoice */
/** @typedef {ApiDto<'OwnShipChoice'>} OwnShipChoice */
/** @typedef {ApiDto<'ShipTypeChoice'>} ShipTypeChoice */

/**
 * Lists entries by their id.
 *
 * @template {{ id?: string }} T
 * @param {T[] | undefined} entries the entries
 * @returns {Map<string, T>} the entries by id
 */
function byId(entries) {
    return new Map((entries ?? []).map((entry) => [/** @type {string} */ (entry.id), entry]));
}

/** The choices of the current data version and the member's ships. */
export class RouteChoices {
    /**
     * @param {ChoicesDto} choices what a request can name
     * @param {ShipsDto} ships the ships to plan with
     */
    constructor(choices, ships) {
        this.dataVersion = choices.dataVersion;
        this.limits = /** @type {Required<ApiDto<'Limits'>>} */ (choices.limits);
        this.systems = choices.starSystems ?? [];
        this.connections = choices.connections ?? [];
        this.categories = choices.categories ?? [];
        this.terminals = choices.terminals ?? [];
        this.commodities = choices.commodities ?? [];
        this.own = ships.own ?? [];
        this.types = ships.types ?? [];
        this.terminalsById = byId(this.terminals);
        this.terminalsByPlace = Map.groupBy(this.terminals, ({ placeId }) => placeId);
        this.commoditiesById = byId(this.commodities);
        this.systemsById = byId(this.systems);
        this.categoriesById = byId(this.categories);
        this.ownById = byId(this.own);
        this.typesById = byId(this.types);
    }

    /**
     * Finds a terminal.
     *
     * @param {string | null | undefined} id its id
     * @returns {TerminalChoice | undefined} the terminal, or undefined when it is not offered
     */
    terminal(id) {
        return id ? this.terminalsById.get(id) : undefined;
    }

    /**
     * Finds a commodity.
     *
     * @param {string | null | undefined} id its id
     * @returns {CommodityChoice | undefined} the commodity, or undefined when it is not offered
     */
    commodity(id) {
        return id ? this.commoditiesById.get(id) : undefined;
    }

    /**
     * Lists every terminal of the place a terminal belongs to.
     *
     * @param {TerminalChoice} terminal the terminal
     * @returns {TerminalChoice[]} the terminals of its place, itself alone without one
     */
    ofPlace(terminal) {
        return terminal.placeId ? (this.terminalsByPlace.get(terminal.placeId) ?? []) : [terminal];
    }

    /**
     * Names a ship of a request.
     *
     * @param {{ hangarShipId?: string | null, shipTypeId?: string | null }} entry the ship
     * @param {OwnShipChoice} [selected] the current choice for a selected hangar ship
     * @returns {string | null} the name, or null when neither the ship nor its type is listed
     */
    shipName({ hangarShipId, shipTypeId }, selected) {
        const own = selected ?? (hangarShipId ? this.ownById.get(hangarShipId) : undefined);
        if (own) {
            const type = localisedName(own.typeName, own.typeNameDe);
            return own.name ? `${own.name} (${type})` : type;
        }
        const type = shipTypeId ? this.typesById.get(shipTypeId) : undefined;
        return type ? localisedName(type.name, type.nameDe) : null;
    }
}
