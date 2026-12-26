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

/** The equipment a place can have, in the order a member reads it (REQ-MAP-016). */

/** @typedef {NonNullable<ApiDto<'StarmapObjectDto'>['equipment']>[number]} Equipment */

/** @type {Record<Equipment, true>} */
const KNOWN = {
    REFINERY: true,
    HOSPITAL: true,
    CLINIC: true,
    REFUEL: true,
    REPAIR: true,
    VEHICLE_SERVICES: true,
    FREIGHT_ELEVATOR: true,
    LOADING_DOCK: true,
    HANGAR_S: true,
    HANGAR_M: true,
    HANGAR_L: true,
    HANGAR_XL: true,
    LANDING_PAD_S: true,
    LANDING_PAD_M: true,
    LANDING_PAD_L: true,
    LANDING_PAD_XL: true,
    DOCKING: true,
    GARAGE: true,
    VEHICLE_DEALER: true,
    VEHICLE_RENTAL: true,
    SHIP_ITEMS: true,
    WEAPONS: true,
    ARMOR: true,
    CLOTHING: true,
    FOOD_COURT: true,
    ACADEMY_OF_SCIENCES: true,
    INTERSTELLAR_TRANSPORT_GUILD: true,
    MERCENARY_GUILD: true,
    UNITED_RESOURCE_WORKERS: true,
    NOTICE_BOARD: true,
    SPECIAL_EVENT: true,
};

/** Every piece of equipment. */
export const ALL_EQUIPMENT = Object.keys(KNOWN);
