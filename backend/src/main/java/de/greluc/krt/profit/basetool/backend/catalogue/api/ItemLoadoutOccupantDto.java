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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The item a loadout port of an item or of a ship type holds from the factory (REQ-P4K-101,
 * REQ-P4K-103).
 *
 * @param gameUuid the item's GUID in the game files
 * @param itemId the catalogue item, or {@code null} when the catalogue has none with that GUID
 * @param name the catalogue item's name, or {@code null} when the catalogue has none with that GUID
 */
public record ItemLoadoutOccupantDto(
    @NotNull UUID gameUuid, @Nullable UUID itemId, @Nullable String name) {}
