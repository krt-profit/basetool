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

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One port of a ship type's or an item's default loadout with its nested ports (REQ-P4K-040,
 * REQ-P4K-101, REQ-P4K-103).
 *
 * @param name the port's name in the game files
 * @param displayName the English display name, a game text, or {@code null}
 * @param displayNameDe the German display name, a game text, or {@code null}
 * @param minSize the smallest item size it takes, or {@code null}
 * @param maxSize the largest item size it takes, or {@code null}
 * @param types the item types it takes, each {@code Type} or {@code Type.SubType}
 * @param portTags the tags it offers
 * @param requiredTags the tags an item must carry
 * @param fixed whether the game keeps a player from swapping its item
 * @param hidden whether the game does not show it
 * @param vehiclePort whether it is a vehicle's own port, a top-level port of a ship type's tree
 * @param pathShared whether another port of its tree has the same path, compared ignoring case
 * @param itemGuid the GUID of its factory occupant, or {@code null} when it holds none or the
 *     export could not resolve it
 * @param itemUnresolved whether the export names an occupant without a GUID it could resolve
 * @param itemId its factory occupant in the catalogue, or {@code null} when it holds none or one
 *     the catalogue does not know
 * @param cargoPurpose what the ship uses its factory cargo grid for, or {@code null} when it holds
 *     none, the export does not state it or the tree is an item's
 * @param ports the nested ports in game order
 */
public record LoadoutPort(
    @NotNull String name,
    @Nullable String displayName,
    @Nullable String displayNameDe,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @NotNull @Unmodifiable List<String> types,
    @NotNull @Unmodifiable List<String> portTags,
    @NotNull @Unmodifiable List<String> requiredTags,
    boolean fixed,
    boolean hidden,
    boolean vehiclePort,
    boolean pathShared,
    @Nullable UUID itemGuid,
    boolean itemUnresolved,
    @Nullable UUID itemId,
    @Nullable CargoPurpose cargoPurpose,
    @NotNull @Unmodifiable List<LoadoutPort> ports) {

  /** What joins the port names of a path. */
  public static final char PATH_SEPARATOR = '/';

  /** The equipment whose hidden ports are shown while they are not fixed. */
  private static final Set<LoadoutSlotKind> SHOWN_WHILE_HIDDEN =
      Collections.unmodifiableSet(
          EnumSet.of(
              LoadoutSlotKind.SHIELD,
              LoadoutSlotKind.COOLER,
              LoadoutSlotKind.POWER_PLANT,
              LoadoutSlotKind.RADAR,
              LoadoutSlotKind.QUANTUM_DRIVE,
              LoadoutSlotKind.FLIGHT_CONTROLLER));

  /**
   * Copies the lists.
   *
   * @param name the port's name in the game files
   * @param displayName the English display name
   * @param displayNameDe the German display name
   * @param minSize the smallest item size it takes
   * @param maxSize the largest item size it takes
   * @param types the item types it takes
   * @param portTags the tags it offers
   * @param requiredTags the tags an item must carry
   * @param fixed whether the game keeps a player from swapping its item
   * @param hidden whether the game does not show it
   * @param vehiclePort whether it is a vehicle's own port
   * @param pathShared whether another port of its tree has the same path
   * @param itemGuid the GUID of its factory occupant
   * @param itemUnresolved whether the export could not resolve its occupant
   * @param itemId its factory occupant in the catalogue
   * @param cargoPurpose what the ship uses its factory cargo grid for
   * @param ports the nested ports
   */
  public LoadoutPort {
    types = List.copyOf(types);
    portTags = List.copyOf(portTags);
    requiredTags = List.copyOf(requiredTags);
    ports = List.copyOf(ports);
  }

  /**
   * Tells whether a member sees the port as one of its ship's: a visible one, or a hidden one that
   * is not fixed and takes a shield, a cooler, a power plant, a radar, a quantum drive or a flight
   * controller.
   *
   * @return {@code true} when the port is shown
   */
  public boolean shown() {
    return !hidden
        || (!fixed
            && types.stream().map(LoadoutSlotKind::ofType).anyMatch(SHOWN_WHILE_HIDDEN::contains));
  }

  /**
   * Builds the port's path.
   *
   * @param parentPath the path of the port above it, or {@code null} for a top-level port
   * @return the port names from the top down joined with {@value #PATH_SEPARATOR}
   */
  @NotNull
  public String path(@Nullable String parentPath) {
    return joined(parentPath, name);
  }

  /**
   * Joins a port's name to the path above it.
   *
   * @param parentPath the path of the port above it, or {@code null} for a top-level port
   * @param name the port's name
   * @return the port's path
   */
  @NotNull
  public static String joined(@Nullable String parentPath, @NotNull String name) {
    return parentPath == null ? name : parentPath + PATH_SEPARATOR + name;
  }
}
