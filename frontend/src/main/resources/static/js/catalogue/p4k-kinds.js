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

/** The P4K kinds the admin pages filter by, in display order. */
export const P4K_KINDS = [
    'MANUFACTURER',
    'ITEM',
    'SHIP',
    'COMMODITY',
    'BLUEPRINT',
    'STARMAP_OBJECT',
    'SHOP',
    'RESOURCE_GROUP',
    'BLUEPRINT_CATEGORY',
    'SHIP_PLEDGE',
    'REPUTATION_STANDING',
    'REPUTATION_SCOPE',
    'REPUTATION_CONTEXT',
    'FACTION_REPUTATION',
    'REPUTATION_PERK_LIST',
    'GAME_FACTION',
    'BLUEPRINT_POOL',
    'CONTRACT',
    'CONTRACT_SCENARIO',
    'RESOURCE_TYPE',
    'CARGO_LOADING_RULE',
];

/** The one kind no correction can address (REQ-P4K-091). */
export const UNCORRECTABLE_KIND = 'SHIP_PLEDGE';
