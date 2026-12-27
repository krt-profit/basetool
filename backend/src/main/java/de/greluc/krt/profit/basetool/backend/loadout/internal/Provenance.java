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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a member recorded about the part of a slot (REQ-LOADOUT-007).
 *
 * @param acquisition how the member got it
 * @param blueprintGuid the P4K GUID of the blueprint it was crafted from, or {@code null}
 * @param qualities the qualities that differ from 500, by recipe position
 */
record Provenance(
    @NotNull Acquisition acquisition,
    @Nullable UUID blueprintGuid,
    @NotNull @Unmodifiable Map<BlueprintRecipePosition, Integer> qualities) {

  /** Nothing is stated. */
  static final Provenance UNKNOWN = new Provenance(Acquisition.UNKNOWN, null, Map.of());

  /**
   * Copies the qualities in their order.
   *
   * @param acquisition how the member got the part
   * @param blueprintGuid the blueprint
   * @param qualities the qualities
   */
  Provenance {
    qualities = Collections.unmodifiableMap(new LinkedHashMap<>(qualities));
  }

  /**
   * Tells whether the part was crafted.
   *
   * @return {@code true} for {@link Acquisition#CRAFTED}
   */
  boolean crafted() {
    return acquisition == Acquisition.CRAFTED;
  }

  /**
   * Tells whether something is stated that only a crafted part has.
   *
   * @return {@code true} with a blueprint or a quality
   */
  boolean statesCrafting() {
    return blueprintGuid != null || !qualities.isEmpty();
  }
}
