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

/** Finds the texts of a flight, of which a mission's flight has some of its own (REQ-TRADE-162). */

/**
 * The texts that speak of a flight as the member's alone. A mission's flight belongs to its fleet and has
 * them under the same name behind `mission.`.
 */
export const FLEET_TEXTS = [
    'flight.abandon.text',
    'flight.abandon.title',
    'flight.adjust.note',
    'flight.card.untick',
    'flight.device',
    'flight.finish.text',
    'flight.foreign',
    'flight.last.full',
    'flight.last.round',
    'flight.over',
    'flight.prices',
    'flight.ships.gone',
    'flight.start.changed',
    'flight.store.changed',
    'flight.store.hint',
    'flight.store.text',
];

/**
 * Names the text that fits a flight.
 *
 * @param {{ mission?: unknown }} flight the flight, or what else tells whether it is one of a mission
 * @param {string} key the name of the text for a member's own flight
 * @returns {string} the name of the text for this flight
 */
export const flightKey = ({ mission }, key) =>
    mission && FLEET_TEXTS.includes(key) ? `mission.${key}` : key;
