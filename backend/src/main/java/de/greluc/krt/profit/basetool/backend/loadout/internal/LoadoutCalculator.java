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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshness;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshnessReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Computes the values of a resolved loadout (REQ-LCALC-003). Callers hold a transaction. */
@Component
@RequiredArgsConstructor
public class LoadoutCalculator {

  /** The version of p4kx's formula contract every value follows (REQ-LCALC-002). */
  static final int FORMULA_VERSION = 3;

  private final CountedParts countedParts;
  private final CatalogueFreshnessReader catalogueFreshness;

  /**
   * Reads the mounted parts whose values add up.
   *
   * @param resolved the resolved loadout
   * @return the parts in game order of their slots
   */
  @NotNull
  List<CountedPart> parts(@NotNull ResolvedLoadout resolved) {
    return countedParts.of(resolved);
  }

  /**
   * Adds up some parts.
   *
   * @param type the ship type
   * @param equipment the equipment the loadout was resolved from
   * @param resolved the resolved loadout
   * @param parts its parts, from {@link #parts}
   * @return the values
   */
  @NotNull
  LoadoutValuesDto values(
      @NotNull ShipType type,
      @NotNull LoadoutEquipment equipment,
      @NotNull ResolvedLoadout resolved,
      @NotNull List<CountedPart> parts) {
    List<WeaponGroups.FiredMount> mounts =
        WeaponGroups.of(resolved, type.getCrewMax(), equipment.assignments(), parts);
    return LoadoutValuesDto.of(parts, mounts, type.getHealth(), type.getPowerPools());
  }

  /**
   * Names the Build the values are read from.
   *
   * @return its version, or {@code null} before the first import
   */
  @Nullable
  String build() {
    return catalogueFreshness.latestApplied().map(CatalogueFreshness::buildVersion).orElse(null);
  }
}
