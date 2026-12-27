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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One entry of {@code loadouts} (contract, "Loadouts"): the Default Loadout of a ship or an item,
 * resolved into a port tree.
 *
 * @param entityGuid the GUID of the entry in {@code ships} or {@code items}
 * @param entityKind {@code ship}, {@code item} or a value the game adds
 * @param issues the codes of what kept part of the Loadout from being read; empty when all was read
 * @param ports the top-level ports
 * @param unusable the fields that keep the ports from being usable as a whole, in their order:
 *     those with a value that cannot be read or, without one, those a port lacks
 */
public record P4kLoadoutDto(
    @Nullable String entityGuid,
    @Nullable String entityKind,
    @Nullable List<String> issues,
    @Nullable List<P4kLoadoutPortDto> ports,
    @NotNull @Unmodifiable List<String> unusable) {

  /** The {@code entityKind} of a ship's loadout. */
  public static final String SHIP = "ship";

  /** The {@code entityKind} of an item's loadout. */
  public static final String ITEM = "item";

  /**
   * Copies the fields.
   *
   * @param entityGuid the owner
   * @param entityKind the owner's kind
   * @param issues the issue codes
   * @param ports the top-level ports
   * @param unusable the fields that cannot be used
   */
  public P4kLoadoutDto {
    unusable = List.copyOf(unusable);
  }

  /**
   * Whether every value of the ports could be used.
   *
   * @return {@code false} for ports that must not replace stored ones
   */
  public boolean isWhole() {
    return unusable.isEmpty();
  }

  /**
   * Whether the loadout belongs to an entry of {@code ships}.
   *
   * @return {@code true} for {@code entityKind = ship}
   */
  public boolean isShip() {
    return SHIP.equals(entityKind);
  }

  /**
   * Whether the loadout belongs to an entry of {@code items}.
   *
   * @return {@code true} for {@code entityKind = item}
   */
  public boolean isItem() {
    return ITEM.equals(entityKind);
  }
}
