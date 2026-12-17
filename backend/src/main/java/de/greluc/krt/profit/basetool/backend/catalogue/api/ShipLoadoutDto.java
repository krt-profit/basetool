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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A ship type's default loadout from the game files, as the ports a member can fit (REQ-P4K-103).
 *
 * @param shipTypeId the ship type
 * @param itemPortTags the tags the vehicle gives its own ports (REQ-P4K-102), or {@code null} when
 *     the catalogue has not stated them
 * @param requiredItemTags the tags the vehicle requires of the items on its own ports, or {@code
 *     null} when the catalogue has not stated them
 * @param ports the top-level ports in game order, empty when the import stored no tree
 */
public record ShipLoadoutDto(
    @NotNull UUID shipTypeId,
    @Nullable @Unmodifiable List<String> itemPortTags,
    @Nullable @Unmodifiable List<String> requiredItemTags,
    @NotNull @Unmodifiable List<ShipLoadoutPortDto> ports) {

  /**
   * Copies the tags and the ports.
   *
   * @param shipTypeId the ship type
   * @param itemPortTags the tags the vehicle gives its own ports, or {@code null}
   * @param requiredItemTags the tags the vehicle requires of the items on its own ports, or {@code
   *     null}
   * @param ports the top-level ports
   */
  public ShipLoadoutDto {
    itemPortTags = itemPortTags == null ? null : List.copyOf(itemPortTags);
    requiredItemTags = requiredItemTags == null ? null : List.copyOf(requiredItemTags);
    ports = List.copyOf(ports);
  }
}
