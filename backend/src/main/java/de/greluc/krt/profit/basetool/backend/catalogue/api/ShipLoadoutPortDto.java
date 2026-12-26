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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One port of a ship type's default loadout with the constraints an item must meet to take it
 * (REQ-P4K-103). The tags are spelled as the catalogue spells them, a leading {@code $} included.
 *
 * @param path the port names from the ship down to this port, joined with {@code /}
 * @param name the port's name in the game files
 * @param displayName the English display name, a game text, or {@code null}
 * @param displayNameDe the German display name, a game text, or {@code null}
 * @param minSize the smallest item size it takes, or {@code null}
 * @param maxSize the largest item size it takes, or {@code null}
 * @param types the item types it takes, each {@code Type} or {@code Type.SubType}
 * @param fixed whether the game keeps a player from swapping its item
 * @param pathShared whether another port has the same path, so the port keeps its factory occupant
 * @param portTags the tags it offers, which an item's required tags must be among
 * @param requiredTags the tags an item must carry
 * @param occupant the item it holds from the factory, or {@code null} when it holds none
 * @param ports the nested ports in game order
 */
public record ShipLoadoutPortDto(
    @NotNull String path,
    @NotNull String name,
    @Nullable String displayName,
    @Nullable String displayNameDe,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @NotNull @Unmodifiable List<String> types,
    boolean fixed,
    boolean pathShared,
    @NotNull @Unmodifiable List<String> portTags,
    @NotNull @Unmodifiable List<String> requiredTags,
    @Nullable ItemLoadoutOccupantDto occupant,
    @NotNull @Unmodifiable List<ShipLoadoutPortDto> ports) {

  /**
   * Copies the lists.
   *
   * @param path the port's path from the ship
   * @param name the port's name in the game files
   * @param displayName the English display name
   * @param displayNameDe the German display name
   * @param minSize the smallest item size it takes
   * @param maxSize the largest item size it takes
   * @param types the item types it takes
   * @param fixed whether the game keeps a player from swapping its item
   * @param pathShared whether another port has the same path
   * @param portTags the tags it offers
   * @param requiredTags the tags an item must carry
   * @param occupant the item it holds from the factory
   * @param ports the nested ports
   */
  public ShipLoadoutPortDto {
    types = List.copyOf(types);
    portTags = List.copyOf(portTags);
    requiredTags = List.copyOf(requiredTags);
    ports = List.copyOf(ports);
  }
}
