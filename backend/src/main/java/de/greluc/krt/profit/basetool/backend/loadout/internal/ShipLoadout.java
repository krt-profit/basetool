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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import org.jetbrains.annotations.NotNull;

/**
 * What some equipment comes to on a ship type of the current Build.
 *
 * @param dormant whether the type carries no loadouts at present, so no slot is read
 * @param catalogue the snapshot it was resolved against
 * @param resolved the slots; for a dormant one every entry is without a slot
 */
record ShipLoadout(
    boolean dormant, @NotNull LoadoutCatalogue catalogue, @NotNull ResolvedLoadout resolved) {}
